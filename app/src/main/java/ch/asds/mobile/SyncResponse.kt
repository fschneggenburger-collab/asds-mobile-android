package ch.asds.mobile

import org.json.JSONObject
import java.io.IOException
import java.io.InputStream

/** Never acknowledge another envelope or a missing server identity. */
internal object SyncResponse {
    fun verified(requestId: String, row: JSONObject): Boolean =
        requestId.isNotBlank() && row.optString("source_key") == requestId &&
        row.optString("status") == "success" && !row.has("error") &&
        (row.optString("server_id").toIntOrNull() ?: 0) > 0 &&
        (row.optString("revision").toIntOrNull() ?: 0) > 0

    // Also bound chunked responses without a Content-Length.
    fun read(stream: InputStream?, maxChars: Int = 2 * 1024 * 1024): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use { reader ->
            val out = StringBuilder()
            val buf = CharArray(8192)
            while (true) {
                val n = reader.read(buf)
                if (n < 0) break
                if (out.length + n > maxChars) throw IOException("Antwort zu gross")
                out.append(buf, 0, n)
            }
            out.toString()
        }
    }
}
