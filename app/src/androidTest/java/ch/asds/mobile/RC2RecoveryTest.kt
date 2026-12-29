package ch.asds.mobile

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

/** Dedicated, offline emulator. Each phase gets a fresh process, without clearing storage. */
class RC2RecoveryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    init {
        check(android.os.Build.MODEL.contains("sdk"))
        check(android.provider.Settings.Global.getInt(context.contentResolver,
            android.provider.Settings.Global.AIRPLANE_MODE_ON,0)==1)
    }
    private val repo = OfflineRepository.get(context)
    private val url = "https://portal.ihre-wegbegleiterin.ch/custom/asds_mobile/mobile/offline_sync.php"
    private fun asset(name:String) = InstrumentationRegistry.getInstrumentation().context.assets.open(name)
        .bufferedReader().use { it.readText().trim() }

    @Test fun persistentTransmission() {
        val arguments = InstrumentationRegistry.getArguments()
        val phase = arguments.getString("phase") ?: "roundtrip"
        val body = asset("offline-time.txt")
        val key = "offline:android-rc2-offline-001"
        if (phase in setOf("save","roundtrip")) {
            val id = repo.enqueue(url, "POST", body, "", "RC2", key)
            assertEquals(id, repo.enqueue(url, "POST", body, "", "RC2", key))
            assertEquals(1, repo.listQueueRaw().count { it.getString("id") == id })
        }
        val row = repo.listQueueRaw().single { it.optString("draftKey") == key }
        val id = row.getString("id")
        assertEquals(body,row.getString("body"))
        if (phase in setOf("hold","roundtrip")) {
            assertEquals(LegacyOfflineTimeSync.Decision.TRANSIENT,
                LegacyOfflineTimeSync.decision(row,508,asset("android_retry.json")))
            repo.markQueueFailure(id,"HTTP 508")
            assertFalse(repo.readyQueueRaw().any { it.getString("id") == id })
        }
        if (phase in setOf("confirm","roundtrip")) {
            assertEquals(1,rowAfterHold(id).getInt("attempts"))
            assertEquals(body,repo.readyQueueRaw(Long.MAX_VALUE-1).single { it.getString("id")==id }.getString("body"))
            val fresh = asset("android_success.json")
            val replay = asset("android_duplicate.json")
            assertEquals(JSONObject(fresh).getInt("target_id"),JSONObject(replay).getInt("target_id"))
            for (response in listOf(fresh,replay)) {
                assertEquals(LegacyOfflineTimeSync.Decision.CONFIRMED, LegacyOfflineTimeSync.decision(row,200,response))
            }
            repo.removeQueueItem(id,true)
            assertFalse(repo.listQueueRaw().any { it.getString("id")==id })
        }
    }

    private fun rowAfterHold(id:String) = repo.listQueueRaw().single { it.getString("id")==id }

    @Test fun remoteLockSurvivesDisabledBiometrics() {
        val enabled=AppSettings.biometricEnabled(context)
        val force=AppSettings.forceLock(context)
        try {
            AppSettings.setBiometricEnabled(context,false)
            assertTrue(AppSettings.setForceLock(context,true))
            assertTrue(AppSettings.requiresAuthentication(context))
            assertTrue(AppSettings.setForceLock(context,false))
            assertFalse(AppSettings.requiresAuthentication(context))
        } finally {
            AppSettings.setBiometricEnabled(context,enabled)
            assertTrue(AppSettings.setForceLock(context,force))
        }
    }

    @Test fun retryBudgetPreservesLocalRecord() {
        val nonce = UUID.randomUUID().toString()
        val id = repo.enqueue(url,"POST","client_id=$nonce&kind=time&payload=%7B%7D","","Test","offline:$nonce")
        try {
            repeat(7) { repo.markQueueFailure(id,"HTTP 503") }
            assertEquals(Long.MAX_VALUE,rowAfterHold(id).getLong("nextAttemptAt"))
            assertFalse(repo.readyQueueRaw(Long.MAX_VALUE-1).any { it.getString("id")==id })
        } finally { repo.removeQueueItem(id,false) }
    }

    @Test fun legacyEncryptedTemplateMigratesToRoom() {
        val key="r1_time_templates_v1"
        val secure=SecureStore(context)
        val dao=R1RoomDatabase.open(context).documents()
        val before=runBlocking { dao.find(key) }
        val old=secure.readRequired(key,"")
        val value="""[{"label":"RC2-Template","fields":{"km_rate":"0.75"}}]"""
        try {
            runBlocking { dao.delete(key) }
            secure.put(key,value)
            assertEquals("RC2-Template",R1Store(context).templates().getJSONObject(0).getString("label"))
            val migrated = runBlocking { dao.find(key) }!!
            assertFalse(migrated.encryptedJson.contains("RC2-Template"))
            assertEquals(value,secure.decryptFromRoom(migrated.encryptedJson))
            assertEquals(value,secure.readRequired(key,""))
        } finally {
            runBlocking { if (before==null) dao.delete(key) else dao.put(before) }
            if (old.isEmpty()) secure.remove(key) else secure.put(key,old)
        }
    }
}
