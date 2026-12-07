package com.fuzzy.christmas.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val CARD_ENDPOINT = "https://fuzzy-preview.vercel.app/api/cards"
private const val EMAIL_ENDPOINT = "https://fuzzy-preview.vercel.app/api/email"

data class SharedFuzzyCard(val id: String, val shareUrl: String)

/** Creates a public, immutable Fuzzy card link. Authenticated editing is added separately. */
object FuzzyCardClient {
    suspend fun create(theme: String, musicTrack: String, snapshot: JSONObject): SharedFuzzyCard = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("theme", theme)
            .put("musicTrack", musicTrack)
            .put("snapshot", snapshot)
            .toString()
        val json = post(CARD_ENDPOINT, body, "Could not create a share link.")
        SharedFuzzyCard(json.getString("id"), json.getString("shareUrl"))
    }

    /** Emails a wrapped card's link (with its To/From and note) to [email]. */
    suspend fun email(cardId: String, email: String) = withContext(Dispatchers.IO) {
        post(EMAIL_ENDPOINT, JSONObject().put("cardId", cardId).put("email", email).toString(), "The email couldn't be sent.")
        Unit
    }

    private fun post(endpoint: String, body: String, fallbackError: String): JSONObject {
        val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray()) }
            val ok = connection.responseCode in 200..299
            val text = if (ok) connection.inputStream.bufferedReader().use { it.readText() }
            else connection.errorStream?.bufferedReader()?.use { it.readText() }
            val json = runCatching { JSONObject(text.orEmpty()) }.getOrDefault(JSONObject())
            if (!ok) error(json.optString("error", fallbackError))
            return json
        } finally {
            connection.disconnect()
        }
    }
}
