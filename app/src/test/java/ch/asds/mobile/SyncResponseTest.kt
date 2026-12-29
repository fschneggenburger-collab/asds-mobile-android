package ch.asds.mobile

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class SyncResponseTest {
    private val row=JSONObject().put("url","https://portal.ihre-wegbegleiterin.ch/custom/asds_mobile/mobile/offline_sync.php")
        .put("body","client_id=synthetic-abc&kind=time&payload=%7B%7D")
    private fun decision(json:String,code:Int=200)=LegacyOfflineTimeSync.decision(row,code,json)
    private fun success()=JSONObject("""{"ok":true,"status":"success","client_id":"synthetic-abc","target_id":2,"kind":"time"}""")
    @Test fun requiresTarget() {
        for(id in listOf(0,-2,1.25,"x","")) assertNotEquals(LegacyOfflineTimeSync.Decision.CONFIRMED,decision(success().put("target_id",id).toString()))
        assertNotEquals(LegacyOfflineTimeSync.Decision.CONFIRMED,decision("""{"ok":true,"status":"success"}"""))
    }
    @Test fun rejectsWrongRecord() {
        for(key in listOf("client_id","kind","error","status","ok"))
            assertEquals(LegacyOfflineTimeSync.Decision.HOLD,decision(success().put(key,"other").toString()))
    }
    @Test fun successfulDuplicateIsConfirmed() {
        assertEquals(LegacyOfflineTimeSync.Decision.CONFIRMED,decision(success().put("duplicate",true).toString()))
    }
    @Test fun forbiddenNeverClears() {
        for(c in listOf(401,403,409,426)) assertEquals(LegacyOfflineTimeSync.Decision.HOLD,decision(success().toString(),c))
    }
    @Test fun gatewayErrorsNeverClear() {
        for(c in listOf(503,504,508)) assertEquals(LegacyOfflineTimeSync.Decision.TRANSIENT,decision(success().toString(),c))
    }
    @Test fun diagnosticsAvoidPersonalData() {
        assertFalse(LegacyOfflineTimeSync.failureReason(403,"""{"code":"private","error":"private"}""").contains("private"))
    }
    @Test fun responseBounded() {
        assertEquals("äbc",SyncResponse.read("äbc".byteInputStream(),3))
        assertThrows(IOException::class.java){SyncResponse.read("abcdef".byteInputStream(),5)}
    }
    @Test fun r1AcknowledgementIsBoundToEnvelope() {
        val ack=JSONObject("""{"source_key":"synthetic","status":"success","server_id":23,"revision":4}""")
        assertTrue(SyncResponse.verified("synthetic",ack))
        assertFalse(SyncResponse.verified("other",ack))
        for(k in listOf("source_key","server_id","revision","status")) {
            val invalid=JSONObject(ack.toString())
            invalid.remove(k)
            assertFalse(SyncResponse.verified("synthetic",invalid))
        }
    }
}
