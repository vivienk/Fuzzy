package com.fuzzy.christmas.network

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

// Stable deployment: Preview URLs are branch-specific and disappear when the branch is removed.
private const val ENDPOINT = "https://fuzzy-preview.vercel.app/api/tripo"

data class TripoGiftTask(val taskId: String, val progress: Int, val finished: Boolean)

/** Small, dependency-free client for Fuzzy's server-side Tripo proxy. The API key never reaches the APK. */
object TripoGiftClient {
    suspend fun begin(prompt: String): TripoGiftTask = requestJson(
        method = "POST",
        url = ENDPOINT,
        body = JSONObject().put("operation", "object").put("prompt", prompt).toString(),
    ).let { json ->
        TripoGiftTask(json.getString("taskId"), 0, false)
    }

    suspend fun status(taskId: String): TripoGiftTask = requestJson("GET", "$ENDPOINT?taskId=$taskId").let { json ->
        val state = json.optString("status")
        if (state == "failed") error(json.optString("error", "Tripo could not complete this gift."))
        TripoGiftTask(taskId, json.optInt("progress", 0), state == "success")
    }

    suspend fun download(context: Context, taskId: String): File = withContext(Dispatchers.IO) {
        val connection = (URL("$ENDPOINT?taskId=$taskId&download=1&asset=object").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 90_000
        }
        try {
            if (connection.responseCode !in 200..299) error(readError(connection))
            val target = File(context.cacheDir, "tripo-gift-$taskId.glb")
            connection.inputStream.use { input -> target.outputStream().use(input::copyTo) }
            if (target.length() < 1_000) error("Tripo returned an incomplete gift model.")
            target
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun requestJson(method: String, url: String, body: String? = null): JSONObject = withContext(Dispatchers.IO) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 40_000
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toByteArray()) }
            }
        }
        try {
            val text = if (connection.responseCode in 200..299) connection.inputStream.bufferedReader().use { reader -> reader.readText() } else readError(connection)
            val json = JSONObject(text)
            // The proxy won't pay for the same gift twice: a repeat prompt answers 409 with the
            // earlier task's id, so pick that task back up instead of failing.
            val earlierTask = json.optString("taskId")
            if (connection.responseCode == 409 && earlierTask.matches(Regex("[A-Za-z0-9-]{8,}"))) {
                android.util.Log.i("FuzzyWorlds", "Reusing earlier Tripo task for a repeated gift prompt")
                return@withContext json
            }
            if (connection.responseCode !in 200..299) error(json.optString("error", "Tripo request failed."))
            json
        } finally {
            connection.disconnect()
        }
    }

    private fun readError(connection: HttpURLConnection): String = runCatching {
        connection.errorStream?.bufferedReader()?.use { it.readText() } ?: "Tripo request failed (${connection.responseCode})."
    }.getOrElse { "Tripo request failed (${connection.responseCode})." }
}
