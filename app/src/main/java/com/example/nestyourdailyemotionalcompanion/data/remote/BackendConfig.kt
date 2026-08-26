package com.example.nestyourdailyemotionalcompanion.data.remote

import java.net.URI

object BackendUrlValidator {
    const val EMULATOR_DEFAULT = "http://10.0.2.2:8000/"

    fun normalize(value: String): Result<String> = runCatching {
        val candidate = value.trim()
        val uri = URI(candidate)
        require(uri.scheme == "http" || uri.scheme == "https") { "URL must use http or https" }
        require(!uri.host.isNullOrBlank() && uri.userInfo == null && uri.query == null && uri.fragment == null) {
            "Enter a backend origin such as http://192.168.1.20:8000/"
        }
        require(uri.path.isNullOrBlank() || uri.path == "/") { "Do not include an API path" }
        require(uri.port in -1..65535 && uri.port != 0) { "Invalid port" }
        if (uri.scheme == "http") require(isAllowedCleartextHost(uri.host)) {
            "HTTP is limited to emulator, loopback, and private LAN addresses"
        }
        URI(uri.scheme, null, uri.host, uri.port, "/", null, null).toASCIIString()
    }

    private fun isAllowedCleartextHost(host: String): Boolean {
        if (host == "10.0.2.2" || host == "localhost" || host == "127.0.0.1") return true
        val parts = host.split('.').mapNotNull(String::toIntOrNull)
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        return parts[0] == 10 ||
            (parts[0] == 172 && parts[1] in 16..31) ||
            (parts[0] == 192 && parts[1] == 168) ||
            (parts[0] == 169 && parts[1] == 254)
    }
}

internal fun String.apiUrl(path: String): String = trimEnd('/') + "/" + path.trimStart('/')
