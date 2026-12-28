package ch.asds.mobile

import org.json.JSONObject
import java.net.URLDecoder

/**
 * 2.0.2 legacy offline-sync safety rules.
 *
 * The old queue_v1 is retained byte-for-byte in SecureStore. A submission is
 * removed only after affirmative application-level acknowledgement. Neither
 * HTTP 302 login redirects nor HTTP 200 with an error JSON may delete entries.
 */
internal object LegacyOfflineTimeSync {
    enum class Decision { CONFIRMED, TRANSIENT, HOLD }

    private fun formField(body: String, name: String): String {
        val encoded = body.split('&').firstOrNull { it.substringBefore('=') == name }
            ?.substringAfter('=', "") ?: return ""
        return try { URLDecoder.decode(encoded, "UTF-8") } catch (_: Exception) { "" }
    }

    fun requiresV201Server(queueItem: JSONObject): Boolean {
        if (!queueItem.optString("url").contains("/offline_sync.php")) return false
        if (formField(queueItem.optString("body"), "kind") != "time") return false
        val payload = try {
            JSONObject(formField(queueItem.optString("body"), "payload"))
        } catch (_: Exception) { return true } // Fail closed on malformed time payload
        val km = payload.optString("billable_km", payload.optString("km", "0"))
            .replace(',', '.').toDoubleOrNull() ?: return true
        val appointment = payload.optString("appointment_id", "0").toIntOrNull() ?: 0
        return km > 0.0 || appointment > 0
    }

    fun spanUnsupported(item: JSONObject, config: String): Boolean {
        if (!item.optString("url").contains("/offline_sync.php")) return false
        val body = item.optString("body")
        if (formField(body, "kind") != "time") return false
        return runCatching {
            val p = JSONObject(formField(body, "payload"))
            val extended = p.has("end_date") || p.has("break_minutes")
            extended && JSONObject(config).let {
                !it.optBoolean("ok") || it.optJSONObject("capabilities")?.optJSONObject("features")
                    ?.optBoolean("time_span_breaks") != true
            }
        }.getOrDefault(true)
    }

    fun supportsV201Server(offlineConfig: String): Boolean = try {
        val cfg = JSONObject(offlineConfig)
        cfg.optBoolean("ok") && cfg.optString("contract_version") == "1.0" &&
            cfg.optJSONObject("capabilities")?.optJSONObject("features")
                ?.optBoolean("billable_km_on_time") == true
    } catch (_: Exception) { false }

    fun decision(item: JSONObject, code: Int, responseBody: String): Decision {
        if (code < 200 || code >= 300) {
            return if (code == 408 || code == 429 || code >= 500) Decision.TRANSIENT else Decision.HOLD
        }
        if (!item.optString("url").contains("/offline_sync.php")) return Decision.HOLD
        val json = try { JSONObject(responseBody) } catch (_: Exception) { return Decision.TRANSIENT }
        if (json.opt("ok") != true) {
            return if (json.optBoolean("retryable", false)) Decision.TRANSIENT else Decision.HOLD
        }
        val status = json.optString("status", "")
        // Old server versions return ok=true + target_id, 2.0.1 has success status.
        if (status.isNotBlank() && status !in setOf("success", "done")) return Decision.HOLD
        val body = item.optString("body")
        val id = formField(body, "client_id")
        val kind = formField(body, "kind")
        if (id.isBlank() || kind.isBlank() || json.has("error") || json.has("code") ||
            (json.has("client_id") && json.optString("client_id") != id) ||
            (json.has("kind") && json.optString("kind") != kind)) return Decision.HOLD
        return if (json.optString("target_id").toLongOrNull()?.let { it > 0 } == true) {
            Decision.CONFIRMED
        } else Decision.TRANSIENT
    }

    fun failureReason(code: Int, body: String): String {
        val remote = try { JSONObject(body) } catch (_: Exception) { null }
        return when (remote?.optString("code")) {
            "FORBIDDEN" -> "Zugriff verweigert"
            "DUPLICATE_MISMATCH", "CONFLICT" -> "Konflikt. Eintrag prüfen."
            "VALIDATION_ERROR" -> "Eingaben prüfen"
            else -> if (code in 200..299) "Keine eindeutige Bestätigung" else "HTTP $code"
        }
    }
}
