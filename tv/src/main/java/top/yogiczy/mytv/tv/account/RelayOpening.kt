package top.yogiczy.mytv.tv.account

import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.atomic.AtomicReference

// One pending first GET, owned by one tune. Never replay it on refresh,
// on a different session, or after a live segment could have rolled over.
internal class RelayOpening(
    response: Response,
    val window: RelayStandby.Window? = null,
    private val nowMs: () -> Long,
) : Interceptor {
    private val received = nowMs()
    private val pending = AtomicReference<Response?>(response)

    private fun withinLifetime() = nowMs() - received in 0L..2_000L
    internal fun isFresh() = pending.get() != null && withinLifetime()

    internal fun take(request: Request): Response? {
        val response = pending.getAndSet(null) ?: return null
        val original = response.request
        if (!withinLifetime() || request.method != "GET" ||
            request.url != original.url || request.header("Range") != null ||
            request.header("Authorization") != original.header("Authorization") ||
            request.header("User-Agent") != original.header("User-Agent")
        ) {
            response.close()
            return null
        }
        return response.newBuilder().request(request).build()
    }

    override fun intercept(chain: Interceptor.Chain): Response =
        take(chain.request()) ?: chain.proceed(chain.request())
}
