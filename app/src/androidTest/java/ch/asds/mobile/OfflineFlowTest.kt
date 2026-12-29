package ch.asds.mobile

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OfflineFlowTest {
    @Test fun continuityAfterDebugUpgrade() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val repo = OfflineRepository.get(ctx)
        // Explicitly select the fixture check for the 211 -> 221 run.
        if (InstrumentationRegistry.getArguments().getString("from211") != "true") return
        assertEquals(221, BuildConfig.VERSION_CODE)
        if (InstrumentationRegistry.getArguments().getString("pairFixture") == "true") {
            assertTrue(AppSettings.notificationsEnabled(ctx))
            assertEquals(95000L, AppSettings.lockTimeoutMillis(ctx))
            val original=SecureStore(ctx).readRequired("fixture_original_instance","")
            assertTrue(original.isNotBlank())
            assertEquals(original,AppSettings.instanceId(ctx))
            val host="https://example.invalid/custom/asds_mobile/mobile/"
            assertTrue(android.webkit.CookieManager.getInstance().getCookie(host)
                ?.contains("ASDSMOBILE_TOKEN=synthetic-211")==true)
        }
        assertEquals("Test-Vorlage",repo.loadDraft("synthetic211"))
        assertEquals("Synthetic 211",R1Store(ctx).draft().getString("description"))
        assertEquals(71,JSONObject(repo.offlineConfig()).getJSONArray("customers").getJSONObject(0).getInt("id"))
        assertEquals(1,repo.listQueueRaw().count { it.optString("body").startsWith("client_id=synthetic-211&") })
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Test fun offlineAppointmentPauseExpenseAndTrip() {
        val inst=InstrumentationRegistry.getInstrumentation()
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val html=ctx.assets.open("offline_capture.html").bufferedReader().use { it.readText() }
        val js=ctx.assets.open("offline_time_202.js").bufferedReader().use { it.readText() }
        val harness=inst.context.assets.open("offline_fixture.js").bufferedReader().use { it.readText() }
        val page=html.replace("<script src=\"offline_time_202.js\"></script>", "<script>$js\n$harness</script>")
        val done=CountDownLatch(1)
        var actual="no callback"
        lateinit var view:WebView
        inst.runOnMainSync {
            view=WebView(ctx)
            view.settings.blockNetworkLoads=true
            view.settings.javaScriptEnabled=true
            view.addJavascriptInterface(object {
                @JavascriptInterface fun result(text:String) {
                    actual=text
                    done.countDown()
                }
            },"Fixture")
            view.webViewClient=object:WebViewClient(){
                override fun onPageFinished(v:WebView,url:String) {
                    v.evaluateJavascript("runScenario().then(()=>Fixture.result('ok'),e=>Fixture.result(String(e)))",null)
                }
            }
            view.loadDataWithBaseURL("https://example.invalid/",page,"text/html","utf-8",null)
        }
        try {
            assertTrue("offline WebView timed out", done.await(25,TimeUnit.SECONDS))
            assertEquals("ok",actual)
        } finally {
            inst.runOnMainSync { view.destroy() }
        }
    }
}
