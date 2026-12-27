package ch.asds.mobile
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.*
class Seed211Test {
    @Test fun seed() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        check(BuildConfig.VERSION_CODE == 211)
        val repo=OfflineRepository(ctx)
        repo.saveDraft("synthetic211","Beispiel","Test-Vorlage")
        repo.enqueue("https://portal.ihre-wegbegleiterin.ch/custom/asds_mobile/mobile/offline_sync.php","POST","client_id=synthetic-211&kind=time&payload=%7B%7D","","Test","offline:synthetic-211")
        repo.setOfflineConfig("""{"ok":true,"server_version":"2.1.7","customers":[{"id":71,"label":"Test"}]}""")
        R1Store(ctx).saveDraft(JSONObject().put("description","Synthetic 211"))
        // Force SharedPreferences to flush before instrumentation kills this process.
        assertTrue(ctx.getSharedPreferences("asds_secure_store",Context.MODE_PRIVATE).edit().commit())
        assertTrue(ctx.getSharedPreferences("asds_offline_state",Context.MODE_PRIVATE).edit().commit())
        assertEquals("Test-Vorlage",repo.loadDraft("synthetic211"))
    }
}
