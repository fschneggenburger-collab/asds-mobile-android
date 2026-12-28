package ch.asds.mobile

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.net.Socket
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in. Two instrumentation processes connected only to a fixed local fixture via adb reverse. */
class LoopbackTest {
    private val context=ApplicationProvider.getApplicationContext<Context>()
    private val fixture=InstrumentationRegistry.getInstrumentation().context
    private val realPath="https://portal.ihre-wegbegleiterin.ch/custom/asds_mobile/mobile/offline_sync.php"
    private val key="offline:android-rc2-offline-001"

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildOfflineBody(): String {
        val script=context.assets.open("offline_time_202.js").bufferedReader().use { it.readText() }
        val inst=InstrumentationRegistry.getInstrumentation()
        val ready=CountDownLatch(1)
        var encoded=""
        lateinit var view: WebView
        inst.runOnMainSync {
            view=WebView(context)
            view.settings.blockNetworkLoads=true
            view.settings.javaScriptEnabled=true
            view.webViewClient=object: WebViewClient(){
                override fun onPageFinished(v: WebView,url: String) {
                    v.evaluateJavascript("""
                        (function(){
                          var data={work_date:'2026-12-28',start_time:'23:00',end_date:'2026-12-29',end_time:'01:30',
                            break_minutes:'30',billable_km:'12.55',km_rate:'0.80',fk_soc:'9',appointment_id:'12',description:'RC2 Test',billable:1};
                          var result=ASDSOfflineTimeV202.buildTimePayload(data,[{id:12,customer_id:9}]);
                          return 'client_id=android-rc2-offline-001&kind=time&payload='+encodeURIComponent(JSON.stringify(result.data));
                        })()
                    """.trimIndent()) { encoded=it;ready.countDown() }
                }
            }
            view.loadDataWithBaseURL("https://example.invalid/","<script>$script</script>","text/html","utf-8",null)
        }
        try {
            assertTrue(ready.await(25,TimeUnit.SECONDS))
            return JSONArray("[$encoded]").getString(0)
        } finally { inst.runOnMainSync { view.destroy() } }
    }

    // No changes to the app's HTTPS restriction. No device credentials leave the emulator.
    private fun post(path:String,body:String):ServerClient.Response {
        val bytes=body.toByteArray()
        Socket().use { client ->
            client.connect(InetSocketAddress("127.0.0.1",43712),5000)
            client.soTimeout=15000
            val head="POST /$path HTTP/1.0\r\nHost: 127.0.0.1\r\nConnection: close\r\n"+
                "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: ${bytes.size}\r\n\r\n"
            client.getOutputStream().apply {write(head.toByteArray());write(bytes);flush()}
            val raw=SyncResponse.read(client.getInputStream())
            val status=raw.substringBefore("\r\n").split(" ")[1].toInt()
            return ServerClient.Response(status,raw.substringAfter("\r\n\r\n"))
        }
    }

    @Test fun transferAfterRestart() {
        val phase=InstrumentationRegistry.getArguments().getString("loopback")
        assumeTrue(phase in listOf("save","send"))
        check(android.os.Build.MODEL.contains("sdk"))
        check(android.provider.Settings.Global.getInt(context.contentResolver,android.provider.Settings.Global.AIRPLANE_MODE_ON,0)==1)
        val repo=OfflineRepository.get(context)
        val body=fixture.assets.open("offline-time.txt").bufferedReader().use{it.readText().trim()}
        if(phase=="save") {
            val captured=buildOfflineBody()
            assertEquals(body,captured)
            repo.enqueue(realPath,"POST",captured,"","RC2",key)
            assertEquals(1,repo.listQueueRaw().count{it.optString("draftKey")==key})
            return
        }
        fun queued()=repo.listQueueRaw().single{it.optString("draftKey")==key}
        val row=queued()
        assertEquals(body,row.getString("body"))
        val id=row.getString("id")
        fun request(path:String,expected:Int,decision:LegacyOfflineTimeSync.Decision,custom:String?=null):JSONObject {
            val response=post(path,custom?:queued().getString("body"))
            assertEquals(path,expected,response.code)
            assertEquals(path,decision,LegacyOfflineTimeSync.decision(row,response.code,response.body))
            return JSONObject(response.body)
        }
        val hold=LegacyOfflineTimeSync.Decision.HOLD
        val confirmed=LegacyOfflineTimeSync.Decision.CONFIRMED
        request("anonymous",401,hold)
        for (code in listOf(503,504,508)) {
            request(code.toString(),code,LegacyOfflineTimeSync.Decision.TRANSIENT)
            repo.markQueueFailure(id,"HTTP $code")
            assertFalse(repo.readyQueueRaw().any{it.getString("id")==id})
            assertEquals(body,queued().getString("body"))
        }
        assertEquals(3,queued().getInt("attempts"))
        val fresh=request("upload",200,confirmed)
        assertEquals(12,fresh.getInt("appointment_id"))
        assertEquals("android-rc2-offline-001",fresh.getString("client_id"))
        // Simulate loss of the first acknowledgement before local removal.
        request("upload",409,hold,body.replace("RC2%20Test","RC2%20Conflict"))
        val wrong=body.replace("offline-001","offline-999").replace("appointment_id%22%3A%2212%22","appointment_id%22%3A%22999%22")
        request("upload",409,hold,wrong)
        val replay=request("upload",200,confirmed)
        assertTrue(replay.getBoolean("duplicate"))
        assertEquals(fresh.getInt("target_id"),replay.getInt("target_id"))
        repo.removeQueueItem(id,true)
        assertFalse(repo.listQueueRaw().any{it.getString("id")==id})
    }
}
