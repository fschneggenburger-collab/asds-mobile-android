package ch.asds.mobile

import java.net.URI
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** A single budget for native traffic, independent of WorkManager's periodic/one-off IDs. */
internal class PortalLoad(private val now: () -> Long = System::currentTimeMillis) {
    @Volatile private var until = 0L
    private var lastResume = 0L

    fun blocked() = now() < until

    @Synchronized fun resumeDue(): Boolean {
        if (blocked() || now() - lastResume in 0L until 120_000L && lastResume != 0L) return false
        lastResume = now()
        return true
    }

    @Synchronized fun observe(code: Int, retryAfter: String?) {
        if (!overloaded(code)) return
        val current = now()
        val delay = retryAfter?.trim()?.toLongOrNull()?.coerceIn(0, 86_400)?.times(1000L)
            ?: runCatching {
                ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli() - current
            }.getOrDefault(0L)
        until = maxOf(until, current + delay.coerceIn(60_000L, 86_400_000L))
    }

    companion object {
        val shared = PortalLoad()
        fun overloaded(code: Int) = code in setOf(429, 503, 504, 508)
        fun allowedPost(url: String, method: String): Boolean = runCatching {
            val u = URI(url)
            method.equals("POST", true) && u.scheme == "https" &&
                u.rawAuthority == "portal.ihre-wegbegleiterin.ch" &&
                u.rawPath.matches(Regex("/custom/asds_mobile/mobile/[A-Za-z0-9_]+[.]php"))
        }.getOrDefault(false)
    }
}
