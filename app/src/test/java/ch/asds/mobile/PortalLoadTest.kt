package ch.asds.mobile

import org.junit.Test
import org.junit.Assert.*
import org.json.JSONObject
import java.net.URLEncoder

class PortalLoadTest {
    @Test fun overloadedBacksOffAndDoesNotReactivateConflicts() {
        for (code in listOf(429, 503, 504, 508)) {
            var now = 1234L
            val gate = PortalLoad { now }
            assertTrue(gate.resumeDue())
            assertFalse(gate.resumeDue())
            gate.observe(code, "180")
            gate.observe(code, "30")
            now += 179999
            assertTrue(gate.blocked())
            now++
            assertFalse(gate.blocked())
            assertTrue(gate.resumeDue())
            assertEquals(LegacyOfflineTimeSync.Decision.TRANSIENT,
                LegacyOfflineTimeSync.decision(JSONObject(),code,""))
        }
        assertFalse(PortalLoad.overloaded(409))
    }

    @Test fun invalidResponseAndWrongTargetNeverConfirm() {
        val row = JSONObject().put("url", "https://portal.ihre-wegbegleiterin.ch/custom/asds_mobile/mobile/offline_sync.php")
        assertTrue(PortalLoad.allowedPost(row.getString("url"), "post"))
        assertFalse(PortalLoad.allowedPost(row.getString("url").replace("portal.","other."),"POST"))
        assertFalse(PortalLoad.allowedPost(row.getString("url"),"GET"))
        assertEquals(LegacyOfflineTimeSync.Decision.HOLD, LegacyOfflineTimeSync.decision(
            row,200,"""{"ok":true,"status":"conflict","target_id":1}"""))
        assertEquals(LegacyOfflineTimeSync.Decision.HOLD,
            LegacyOfflineTimeSync.decision(JSONObject(),200,"<html>login</html>"))
    }

    @Test fun serverMustSupportPauseBeforeAnyPost() {
        val row=JSONObject().put("url","/offline_sync.php").put("body",
            "kind=time&payload="+URLEncoder.encode("""{"break_minutes":15}""","UTF-8"))
        assertTrue(LegacyOfflineTimeSync.spanUnsupported(row,"{}"))
        assertFalse(LegacyOfflineTimeSync.spanUnsupported(row,
            """{"ok":true,"capabilities":{"features":{"time_span_breaks":true}}}"""))
    }
}
