package app.focustasks.feature.update

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** HTTPS only. [allowLoopbackHttp] is for tests and is `BuildConfig.DEBUG`, so release builds never set it. */
class UrlPolicy(private val allowLoopbackHttp: Boolean) {
    fun allows(url: URL): Boolean = url.protocol == "https" || (allowLoopbackHttp && url.protocol == "http" && url.host == "127.0.0.1")
}

class BlockedUrlException(url: URL) : IOException("Refusing ${url.protocol} URL to ${url.host}")

/** Anonymous GET requests. Redirects are followed by hand so that every hop passes the [UrlPolicy]. */
class UpdateHttp(
    private val policy: UrlPolicy,
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 30_000,
) {
    fun get(address: String, headers: Map<String, String> = emptyMap()): HttpURLConnection {
        var url = URL(address)
        repeat(MAX_REDIRECTS) {
            if (!policy.allows(url)) throw BlockedUrlException(url)
            val connection = url.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = connectTimeoutMillis
            connection.readTimeout = readTimeoutMillis
            connection.useCaches = false
            // Nothing that identifies the user or the device.
            connection.setRequestProperty("User-Agent", USER_AGENT)
            headers.forEach(connection::setRequestProperty)
            if (connection.responseCode !in REDIRECTS) return connection
            val location = connection.getHeaderField("Location") ?: return connection
            connection.disconnect()
            url = URL(url, location)
        }
        throw IOException("Too many redirects")
    }

    private companion object {
        const val USER_AGENT = "FocusTasks-Updater"
        const val MAX_REDIRECTS = 6
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
