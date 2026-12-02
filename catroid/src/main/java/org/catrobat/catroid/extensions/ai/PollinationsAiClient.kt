package org.catrobat.catroid.extensions.ai

import android.content.Context
import android.preference.PreferenceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object PollinationsAiClient {

    private const val PREF_KEY_POLLINATIONS = "pref_pollinations_api_key"
    private const val API_URL = "https://gen.pollinations.ai/v1/chat/completions"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var currentCall: Call? = null

    fun cancelActiveCall() {
        try {
            currentCall?.cancel()
        } catch (ignored: Exception) {}
        currentCall = null
    }

    fun getSavedApiKey(context: Context): String {
        return PreferenceManager.getDefaultSharedPreferences(context)
            .getString(PREF_KEY_POLLINATIONS, "") ?: ""
    }

    fun saveApiKey(context: Context, key: String) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(PREF_KEY_POLLINATIONS, key.trim())
            .apply()
    }

    suspend fun generateExtensionDelta(
        context: Context,
        systemPrompt: String,
        userPrompt: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = getSavedApiKey(context)

        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                Exception("API ключ не указан! Получите его бесплатно на enter.pollinations.ai/keys и вставьте в поле внизу.")
            )
        }

        try {
            val payload = JSONObject().apply {
                put("model", "deepseek-pro")
                put("jsonMode", true)
                put("temperature", 0.1)

                val messages = JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", systemPrompt)
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                }
                put("messages", messages)
            }

            val request = Request.Builder()
                .url(API_URL)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val call = httpClient.newCall(request)
            currentCall = call

            call.execute().use { response ->
                val body = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        Exception("Ошибка API (${response.code}): $body")
                    )
                }

                val jsonResponse = JSONObject(body)
                val choices = jsonResponse.optJSONArray("choices")
                if (choices == null || choices.length() == 0) {
                    return@withContext Result.failure(Exception("Пустой ответ от модели"))
                }

                val content = choices.getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")

                Result.success(extractStrictJson(content))
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            currentCall = null
        }
    }

    private fun extractStrictJson(raw: String): String {
        var clean = raw.trim()

        if (clean.startsWith("{") && clean.contains("\"choices\"")) {
            try {
                val jsonResponse = JSONObject(clean)
                clean = jsonResponse.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
            } catch (ignored: Exception) {}
        }

        val thinkRegex = Regex("<think>[\\s\\S]*?</think>")
        clean = clean.replace(thinkRegex, "").trim()

        if (clean.startsWith("```json", ignoreCase = true)) {
            clean = clean.substring(7)
        } else if (clean.startsWith("```")) {
            clean = clean.substring(3)
        }
        if (clean.endsWith("```")) {
            clean = clean.substring(0, clean.length - 3)
        }

        val startIndex = clean.indexOf('{')
        val endIndex = clean.lastIndexOf('}')
        if (startIndex != -1 && endIndex != -1 && endIndex >= startIndex) {
            clean = clean.substring(startIndex, endIndex + 1)
        }

        return clean.trim()
    }
}
