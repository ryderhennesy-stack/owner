package com.vbrowser.vpnclient.vpn

import org.json.JSONArray
import org.json.JSONObject

object ProfileStorage {

    fun toJson(profiles: List<XrayProfile>): String {
        val array = JSONArray()
        profiles.forEach { array.put(toJsonObject(it)) }
        return array.toString()
    }

    fun fromJson(json: String): List<XrayProfile> {
        if (json.isBlank()) return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { index ->
                runCatching { fromJsonObject(array.getJSONObject(index)) }.getOrNull()
            }

        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun toJsonObject(profile: XrayProfile): JSONObject = JSONObject().apply {
        put("name", profile.name)
        put("protocol", profile.protocol)
        put("address", profile.address)
        put("port", profile.port)
        put("id", profile.id)
        put("alterId", profile.alterId)
        put("security", profile.security)
        put("method", profile.method)
        put("tlsMode", profile.tlsMode)
        put("sni", profile.sni)
        put("fingerprint", profile.fingerprint)
        put("publicKey", profile.publicKey)
        put("shortId", profile.shortId)
        put("spiderX", profile.spiderX)
        put("flow", profile.flow)
        put("network", profile.network)
        put("wsPath", profile.wsPath)
        put("wsHost", profile.wsHost)
        put("serviceName", profile.serviceName)
        put("alpn", profile.alpn)
        put("allowInsecure", profile.allowInsecure)
        put("wireguardIni", profile.wireguardIni)
    }

    private fun fromJsonObject(obj: JSONObject): XrayProfile? {
        val profile = parseJsonObject(obj)
        val valid = profile.protocol.isNotEmpty() &&
            profile.address.isNotEmpty() &&
            profile.port in 1..65535 &&
            (profile.id.isNotEmpty() || profile.method.isNotEmpty())
        return if (valid) profile else null
    }

    private fun parseJsonObject(obj: JSONObject): XrayProfile = XrayProfile(
        name = obj.optString("name"),
        protocol = obj.optString("protocol"),
        address = obj.optString("address"),
        port = obj.optInt("port"),
        id = obj.optString("id"),
        alterId = obj.optInt("alterId"),
        security = obj.optString("security", "auto"),
        method = obj.optString("method"),
        tlsMode = obj.optString("tlsMode"),
        sni = obj.optString("sni"),
        fingerprint = obj.optString("fingerprint"),
        publicKey = obj.optString("publicKey"),
        shortId = obj.optString("shortId"),
        spiderX = obj.optString("spiderX"),
        flow = obj.optString("flow"),
        network = obj.optString("network", "tcp"),
        wsPath = obj.optString("wsPath"),
        wsHost = obj.optString("wsHost"),
        serviceName = obj.optString("serviceName"),
        alpn = obj.optString("alpn"),
        allowInsecure = obj.optBoolean("allowInsecure"),
        wireguardIni = obj.optString("wireguardIni")
    )
}
