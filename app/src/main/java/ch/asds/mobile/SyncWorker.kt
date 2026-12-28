package ch.asds.mobile

import android.content.Context
import android.webkit.CookieManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class SyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    companion object {
        private val singleFlight = Mutex()
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        singleFlight.withLock {
            if (PortalLoad.shared.blocked()) retryLater() else synchronize()
        }
    }

    private fun retryLater() = if (runAttemptCount < 4) Result.retry() else Result.success()

    private fun synchronize(): Result {
        val repository = OfflineRepository.get(applicationContext)
        val ready = repository.readyQueueRaw()
        // Check pairing and pending remote commands before uploading sensitive records.
        val r1 = R1Store(applicationContext)
        fun allSent() = repository.queueCount() == 0 && r1.queue().let { queue ->
            (0 until queue.length()).all { queue.optJSONObject(it)?.optString("status") == "success" }
        }
        val status = try {
            ServerClient.deviceStatus(applicationContext, repository, allSent())
        } catch (_: Exception) { null } ?: return retryLater()
        if (status.optBoolean("not_paired")) {
            CookieManager.getInstance().removeAllCookies(null)
            return Result.success()
        }
        if (!status.optBoolean("ok")) return Result.success()
        handleRemote(status, repository)
        val remote = status.optJSONObject("remote")
        if (listOf("wipe", "logout", "lock").any { remote?.optBoolean(it) == true }) return Result.success()
        runCatching { NotificationWorker(applicationContext).deliver(status) }
        val compatibility = status.optJSONObject("compatibility")?.toString() ?: status.optString("compatibility", "")
        AppSettings.setCompatibilityState(applicationContext, compatibility)
        AppSettings.setLastServerState(applicationContext, JSONObject().put("ok", true)
            .put("server_version", status.optString("server_version")).put("compatibility", compatibility).toString())
        repository.setLastSync()
        var hadTemporaryFailure = ready.size > 10
        for (item in ready.take(10)) {
            val id = item.optString("id")
            if (LegacyOfflineTimeSync.spanUnsupported(item, repository.offlineConfig())) {
                repository.holdQueueItem(id, "Server für Pausen und Folgetage noch nicht bestätigt", true)
                continue
            }
            if (!item.optString("url").substringBefore("?").endsWith("/offline_sync.php")) {
                repository.holdQueueItem(id, "Formular ohne Empfangsbestätigung. Entwurf im Portal prüfen.")
                continue
            }
            // Until the Mobile Server 2.0.1 capability is actually cached,
            // never hand extended km/appointment time payloads to a legacy
            // endpoint that might return HTTP 200 while silently dropping them.
            if (LegacyOfflineTimeSync.requiresV201Server(item) &&
                !LegacyOfflineTimeSync.supportsV201Server(repository.offlineConfig())) {
                repository.holdQueueItem(id,
                    "Server 2.0.1 für abrechenbare Kilometer / Termin noch nicht bestätigt", true)
                continue
            }
            try {
                val response = ServerClient.postForm(item)
                when (LegacyOfflineTimeSync.decision(item, response.code, response.body)) {
                    LegacyOfflineTimeSync.Decision.CONFIRMED -> repository.removeQueueItem(id, true)
                    LegacyOfflineTimeSync.Decision.TRANSIENT -> {
                        repository.markQueueFailure(id,
                            LegacyOfflineTimeSync.failureReason(response.code, response.body))
                        hadTemporaryFailure = true
                        if (PortalLoad.shared.blocked()) return retryLater()
                    }
                    LegacyOfflineTimeSync.Decision.HOLD -> {
                        repository.holdQueueItem(id,
                            LegacyOfflineTimeSync.failureReason(response.code, response.body))
                    }
                }
            } catch (_: Exception) {
                // Exact client_id and POST body stay unchanged; the server's
                // unique client-id/payload-hash mapping makes retry idempotent.
                repository.markQueueFailure(id, "Netzwerk-/Übertragungsfehler")
                return retryLater()
            }
        }
        val r1Transient = R1Client.sync(applicationContext)
        if (hadTemporaryFailure || r1Transient || PortalLoad.shared.blocked()) return retryLater()
        if (allSent()) repository.setLastSuccessfulSync()
        return Result.success()
    }

    private fun handleRemote(status: JSONObject, repository: OfflineRepository) {
        if (status.optBoolean("not_paired")) { CookieManager.getInstance().removeAllCookies(null); return }
        val remote = status.optJSONObject("remote") ?: return
        if (remote.optBoolean("lock")) {
            if (!AppSettings.persistRemoteLock(applicationContext)) return
            try { ServerClient.deviceStatus(applicationContext, repository, acknowledgements = JSONObject().put("ack_lock", true)) } catch (_: Exception) { }
        }
        if (remote.optBoolean("wipe")) {
            try { ServerClient.deviceStatus(applicationContext, repository, acknowledgements = JSONObject().put("ack_remote_wipe", true)) } catch (_: Exception) { }
            // A remote wipe must also remove the additive encrypted Room R1 store.
            R1Store(applicationContext).clearForExplicitWipe()
            repository.clearAll(); CookieManager.getInstance().removeAllCookies(null)
        } else if (remote.optBoolean("logout")) {
            try { ServerClient.deviceStatus(applicationContext, repository, acknowledgements = JSONObject().put("ack_remote_logout", true)) } catch (_: Exception) { }
            CookieManager.getInstance().removeAllCookies(null)
        }
    }
}
