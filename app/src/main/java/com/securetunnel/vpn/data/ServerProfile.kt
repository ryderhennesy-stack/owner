package com.securetunnel.vpn.data

import com.google.gson.annotations.SerializedName

enum class ConfigType(val scheme: String) {
    VLESS("vless"),
    VMESS("vmess"),
    TROJAN("trojan"),
    SHADOWSOCKS("ss");

    companion object {
        fun from(scheme: String): ConfigType? = entries.firstOrNull { it.scheme == scheme.lowercase() }
    }
}

data class ServerProfile(
    @SerializedName("id") var id: String = "",
    @SerializedName("name") var name: String = "",
    @SerializedName("type") var type: String = ConfigType.VLESS.scheme,
    @SerializedName("address") var address: String = "",
    @SerializedName("port") var port: Int = 443,
    @SerializedName("uuid") var uuid: String = "",
    @SerializedName("password") var password: String = "",
    @SerializedName("method") var method: String = "aes-128-gcm",
    @SerializedName("encryption") var encryption: String = "auto",
    @SerializedName("flow") var flow: String = "",
    @SerializedName("network") var network: String = "tcp",
    @SerializedName("security") var security: String = "none",
    @SerializedName("sni") var sni: String = "",
    @SerializedName("fingerprint") var fingerprint: String = "",
    @SerializedName("alpn") var alpn: String = "",
    @SerializedName("publicKey") var publicKey: String = "",
    @SerializedName("shortId") var shortId: String = "",
    @SerializedName("spiderX") var spiderX: String = "",
    @SerializedName("path") var path: String = "",
    @SerializedName("host") var host: String = "",
    @SerializedName("grpcService") var grpcService: String = "",
    @SerializedName("grpcMode") var grpcMode: Boolean = false,
    @SerializedName("headerType") var headerType: String = "",
    @SerializedName("mux") var muxEnabled: Boolean = false
) {
    val configType: ConfigType get() = ConfigType.from(type) ?: ConfigType.VLESS
    val displayName: String get() = name.ifBlank { "$address:$port" }
    val secret: String get() = if (configType == ConfigType.VMESS || configType == ConfigType.VLESS) uuid else password
}
