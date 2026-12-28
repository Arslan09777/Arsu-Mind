package app.arsumind.android.core.network

import app.arsumind.android.core.security.HostValidator
import app.arsumind.android.domain.Constants
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Hardened OkHttp client factory:
 * - No automatic HTTP redirects (prevents cross-host credential forwarding!).
 * - Strict 15s connect timeout, 60s read idle timeout.
 * - Never attaches global interceptors that could log secrets or bodies.
 */
object HttpClientFactory {
    fun create(
        connectTimeoutSeconds: Long = Constants.CONNECT_TIMEOUT_SEC,
        readTimeoutSeconds: Long = Constants.STREAM_IDLE_TIMEOUT_SEC
    ): OkHttpClient {
        return OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true) // Allow IPv6 -> IPv4 route fallback & stale pooled socket recovery
            .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
            .writeTimeout(30L, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val req = chain.request()
                val host = req.url.host
                val resolvedAddr = chain.connection()?.route()?.socketAddress?.address
                if (HostValidator.isBlockedHost(host) ||
                    (resolvedAddr != null && HostValidator.isBlockedAddress(resolvedAddr))
                ) {
                    throw IOException("Blocked destination host")
                }
                chain.proceed(req)
            }
            .build()
    }
}
