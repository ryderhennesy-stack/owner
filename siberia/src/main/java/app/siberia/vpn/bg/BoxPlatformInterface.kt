package app.siberia.vpn.bg

import android.content.Context
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkProperties
import android.net.Network
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import io.nekohasekai.libbox.InterfaceUpdateListener
import io.nekohasekai.libbox.NetworkInterfaceIterator
import io.nekohasekai.libbox.Notification
import io.nekohasekai.libbox.PlatformInterface
import io.nekohasekai.libbox.RoutePrefixIterator
import io.nekohasekai.libbox.StringIterator
import io.nekohasekai.libbox.TunOptions
import io.nekohasekai.libbox.WIFIState
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicReference

class BoxPlatformInterface(
    private val service: SiberiaVpnService,
) : PlatformInterface {

    private val listenerRef = AtomicReference<InterfaceUpdateListener?>(null)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private val connectivity: ConnectivityManager
        get() = service.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    override fun usePlatformAutoDetectInterfaceControl(): Boolean = true

    override fun autoDetectInterfaceControl(fd: Int) {
        service.protect(fd)
    }

    override fun openTun(options: TunOptions): Int {
        if (android.net.VpnService.prepare(service) != null) {
            error("missing VPN permission")
        }
        val builder = service.Builder()
            .setSession("Siberia VPN")
            .setMtu(options.mtu)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            builder.setMetered(false)
        }
        for ((address, prefixLength) in iteratePrefixes(options.inet4Address)) {
            builder.addAddress(address, prefixLength)
        }
        for ((address, prefixLength) in iteratePrefixes(options.inet6Address)) {
            builder.addAddress(address, prefixLength)
        }
        if (options.autoRoute) {
            val dns = runCatching { options.dnsServerAddress }.getOrNull()?.value
            if (!dns.isNullOrBlank()) {
                for (server in dns.split(",").map { it.trim() }.filter { it.isNotEmpty() }) {
                    builder.addDnsServer(server)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val inet4Routes = iteratePrefixes(options.inet4RouteAddress)
                if (inet4Routes.isNotEmpty()) {
                    for ((address, prefixLength) in inet4Routes) builder.addRoute(address, prefixLength)
                } else if (options.inet4Address.hasNext()) {
                    builder.addRoute("0.0.0.0", 0)
                }
                val inet6Routes = iteratePrefixes(options.inet6RouteAddress)
                if (inet6Routes.isNotEmpty()) {
                    for ((address, prefixLength) in inet6Routes) builder.addRoute(address, prefixLength)
                } else if (options.inet6Address.hasNext()) {
                    builder.addRoute("::", 0)
                }
                for ((address, prefixLength) in iteratePrefixes(options.inet4RouteExcludeAddress)) {
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(address), prefixLength))
                }
                for ((address, prefixLength) in iteratePrefixes(options.inet6RouteExcludeAddress)) {
                    builder.excludeRoute(IpPrefix(InetAddress.getByName(address), prefixLength))
                }
            } else {
                for ((address, prefixLength) in iteratePrefixes(options.inet4RouteRange)) {
                    builder.addRoute(address, prefixLength)
                }
                for ((address, prefixLength) in iteratePrefixes(options.inet6RouteRange)) {
                    builder.addRoute(address, prefixLength)
                }
            }
        }
        for (pkg in iterate(options.includePackage)) {
            runCatching { builder.addAllowedApplication(pkg) }
                .onFailure { Log.w(TAG, "addAllowedApplication($pkg) failed", it) }
        }
        for (pkg in iterate(options.excludePackage)) {
            runCatching { builder.addDisallowedApplication(pkg) }
                .onFailure { Log.w(TAG, "addDisallowedApplication($pkg) failed", it) }
        }
        builder.setBlocking(true)
        val pfd: ParcelFileDescriptor = builder.establish()
            ?: error("establish() returned null: VPN permission revoked")
        return pfd.detachFd()
    }

    private fun iteratePrefixes(iterator: RoutePrefixIterator): List<Pair<String, Int>> {
        val result = mutableListOf<Pair<String, Int>>()
        while (iterator.hasNext()) {
            val prefix = iterator.next() ?: continue
            result += prefix.address() to prefix.prefix()
        }
        return result
    }

    private fun iterate(iterator: StringIterator?): List<String> {
        val result = mutableListOf<String>()
        iterator ?: return result
        while (iterator.hasNext()) {
            iterator.next()?.let { result += it }
        }
        return result
    }

    override fun writeLog(message: String) {
        Log.i(TAG, message)
    }

    override fun useProcFS(): Boolean = false

    override fun findConnectionOwner(
        ipProtocol: Int,
        sourceAddress: String,
        sourcePort: Int,
        destinationAddress: String,
        destinationPort: Int,
    ): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uid = connectivity.getConnectionOwnerUid(
                ipProtocol,
                InetSocketAddress(sourceAddress, sourcePort),
                InetSocketAddress(destinationAddress, destinationPort),
            )
            if (uid != -1) return uid
        }
        error("connection owner not found")
    }

    override fun packageNameByUid(uid: Int): String {
        val packages = service.packageManager.getPackagesForUid(uid)
        return packages?.firstOrNull() ?: ""
    }

    override fun uidByPackageName(packageName: String): Int {
        val packageInfo = service.packageManager.getPackageInfo(packageName, 0)
        return packageInfo.applicationInfo?.uid ?: error("package not found: $packageName")
    }

    override fun usePlatformDefaultInterfaceMonitor(): Boolean = true

    override fun startDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        listenerRef.set(listener)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                val name = linkProperties.interfaceName ?: return
                val index = runCatching {
                    NetworkInterface.getByName(name)?.index ?: -1
                }.getOrDefault(-1)
                listener.updateDefaultInterface(name, index)
            }
        }
        networkCallback = callback
        runCatching { connectivity.registerDefaultNetworkCallback(callback) }
            .onFailure { Log.w(TAG, "registerDefaultNetworkCallback failed", it) }
    }

    override fun closeDefaultInterfaceMonitor(listener: InterfaceUpdateListener) {
        listenerRef.compareAndSet(listener, null)
        networkCallback?.let {
            runCatching { connectivity.unregisterNetworkCallback(it) }
            networkCallback = null
        }
    }

    override fun usePlatformInterfaceGetter(): Boolean = false

    override fun getInterfaces(): NetworkInterfaceIterator {
        error("not supported: usePlatformInterfaceGetter is false")
    }

    override fun underNetworkExtension(): Boolean = false

    override fun includeAllNetworks(): Boolean = false

    override fun readWIFIState(): WIFIState? = null

    override fun clearDNSCache() {
    }

    override fun sendNotification(notification: Notification?) {
    }

    companion object {
        private const val TAG = "SiberiaPlatform"
    }
}
