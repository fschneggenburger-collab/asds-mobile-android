package ch.asds.mobile

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Only for a dedicated empty emulator. No network or real device required. */
@RunWith(AndroidJUnit4::class)
class OfflineContinuityTest {
    @Test fun readsExistingEncryptedQueueAndDeduplicatesAcrossWorkers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val secure = SecureStore(context)
        val repository = OfflineRepository.get(context)
        val id = UUID.randomUUID().toString()
        val url = "https://portal.ihre-wegbegleiterin.ch/custom/asds_mobile/mobile/offline_sync.php"
        val old = JSONArray(secure.readRequired("queue_v1","[]"))
        val marker = JSONObject().put("id", id).put("state", "blocked").put("nextAttemptAt",Long.MAX_VALUE)
        old.put(marker)
        secure.put("queue_v1",old.toString())
        try {
            fun submit() = OfflineRepository.get(context).enqueue(url,"POST",
                "client_id=$id&kind=time&payload=%7B%7D", "", "Test", "offline:$id")
            val key = submit()
            try {
                assertEquals(key, submit())
                assertEquals(1,repository.listQueueRaw().count { it.optString("id") == key })
                assertEquals("blocked",repository.listQueueRaw().single { it.optString("id") == id }.getString("state"))
                assertFalse(repository.listQueueForUi().toString().contains("client_id="))
                repository.markQueueFailure(key,"HTTP 508")
                assertFalse(repository.readyQueueRaw().any { it.getString("id") == key })
                assertTrue(repository.listQueueRaw().single { it.getString("id") == key }.getString("body").contains(id))
            } finally {
                repository.removeQueueItem(key, false)
            }
        } finally {
            repository.removeQueueItem(id, false)
        }
    }
}
