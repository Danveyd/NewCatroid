package org.catrobat.catroid.extensions.ai.providers

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.catrobat.catroid.extensions.ai.AiManager
import org.catrobat.catroid.extensions.ai.AiProvider
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GeminiProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String
) : AiProvider {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var currentCall: Call? = null

    override suspend fun generate(
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(Exception("Для Google Gemini необходимо указать API-ключ в настройках!"))
        }

        try {
            // URL: https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={apiKey}
            val formattedModel = if (model.startsWith("models/")) model else "models/$model"
            val url = "${baseUrl.trimEnd('/')}/$formattedModel:generateContent?key=$apiKey"

            val payload = JSONObject().apply {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                })

                val contents = JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                    })
                }
                put("contents", contents)

                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.1)
                    if (jsonMode) {
                        put("responseMimeType", "application/json")
                    }
                })
            }

            val request = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val call = httpClient.newCall(request)
            currentCall = call

            call.execute().use { response ->
                val body = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        Exception("Ошибка Gemini API (${response.code}): $body")
                    )
                }

                val json = JSONObject(body)
                val candidates = json.optJSONArray("candidates")
                if (candidates == null || candidates.length() == 0) {
                    return@withContext Result.failure(Exception("Gemini вернул пустой результат"))
                }

                val candidate = candidates.getJSONObject(0)
                val contentObj = candidate.optJSONObject("content")
                val parts = contentObj?.optJSONArray("parts")

                if (parts == null || parts.length() == 0) {
                    return@withContext Result.failure(Exception("Gemini не сгенерировал текст"))
                }

                val text = parts.getJSONObject(0).optString("text", "")
                val processed = if (jsonMode) AiManager.extractStrictJson(text) else AiManager.stripReasoning(text)
                Result.success(processed)
            }
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            currentCall = null
        }
    }

    override fun cancel() {
        try {
            currentCall?.cancel()
        } catch (ignored: Exception) {}
        currentCall = null
    }
}
