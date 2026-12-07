package com.fuzzy.christmas.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val CARD_ENDPOINT = "https://fuzzy-preview.vercel.app/api/cards"

data class SharedFuzzyCard(val id: String, val shareUrl: String)

/** Creates a public, immutable Fuzzy card link. Authenticated editing is added separately. */
object FuzzyCardClient {
    suspend fun create(theme: String, musicTrack: String, snapshot: JSONObject): SharedFuzzyCard = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("theme", theme)
            .put("musicTrack", musicTrack)
            .put("snapshot", snapshot)
            .toString()
        val connection = (URL(CARD_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 30_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray()) }
            val text = if (connection.responseCode in 200..299) connection.inputStream.bufferedReader().use { it.readText() }
            else connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "{\"error\":\"Could not create a share link.\"}"
            val json = JSONObject(text)
            if (connection.responseCode !in 200..299) error(json.optString("error", "Could not create a share link."))
            SharedFuzzyCard(json.getString("id"), json.getString("shareUrl"))
        } finally {
            connection.disconnect()
        }
    }
}
