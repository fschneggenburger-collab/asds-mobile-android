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
        check(android.os.Build.MODEL.contains("sdk"))
        check(android.provider.Settings.Global.getInt(ctx.contentResolver,android.provider.Settings.Global.AIRPLANE_MODE_ON,0)==1)
        AppSettings.ensureV171SecurityDefaults(ctx)
        AppSettings.setNotificationsEnabled(ctx,true)
        val prefs=ctx.getSharedPreferences("asds_app_settings",Context.MODE_PRIVATE)
        val instance=AppSettings.instanceId(ctx)
        assertTrue(prefs.edit().putLong("lock_timeout_ms",95000L).commit())
        SecureStore(ctx).put("fixture_original_instance",instance)
        val host="https://example.invalid/custom/asds_mobile/mobile/"
        val jar=android.webkit.CookieManager.getInstance()
        jar.setCookie(host,"ASDSMOBILE_TOKEN=synthetic-211; Path=/custom/asds_mobile/; Max-Age=3600; Secure; HttpOnly; SameSite=Strict")
        jar.flush()
        assertTrue(jar.getCookie(host)?.contains("ASDSMOBILE_TOKEN=synthetic-211")==true)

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
