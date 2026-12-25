package io.github.seanlmccullough.localwearable.homeassistant

import java.net.URI
import java.net.URISyntaxException

/** [token] gives full access to the person's Home Assistant account, so never log or display it. */
class Login(
    val address: String,
    val token: String,
) {
    override fun toString(): String = "Login($address)"

    /** What to hide from logs, which people share. Errors such as a failed lookup name the host. */
    val secrets: List<String>
        get() = listOfNotNull(token, runCatching { URI(address).host }.getOrNull())
}

/**
 * Tidies a typed address to `https://host[:port]`, or returns null if it can't be used.
 * Plain HTTP would expose the token to anyone on the network, so only test builds allow it.
 */
fun parseAddress(
    typed: String,
    allowHttp: Boolean,
): String? {
    val text = typed.trim().let { if ("://" in it) it else "https://$it" }
    val uri =
        try {
            URI(text)
        } catch (_: URISyntaxException) {
            return null
        }
    val scheme = uri.scheme.lowercase()
    val isAllowed = scheme == "https" || (allowHttp && scheme == "http")
    if (!isAllowed || uri.host.isNullOrEmpty() || uri.userInfo != null) return null
    val port = if (uri.port == -1) "" else ":${uri.port}"
    return "$scheme://${uri.host.lowercase()}$port"
}
