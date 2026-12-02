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

class OpenAiCompatibleProvider(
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
        try {
            val url = "${baseUrl.trimEnd('/')}/chat/completions"

            val payload = JSONObject().apply {
                put("model", model)
                put("temperature", 0.1)

                if (jsonMode) {
                    try {
                        put("response_format", JSONObject().put("type", "json_object"))
                    } catch (ignored: Exception) {}
                }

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

            val requestBuilder = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))

            if (apiKey.isNotBlank()) {
                requestBuilder.header("Authorization", "Bearer $apiKey")
            }

            val call = httpClient.newCall(requestBuilder.build())
            currentCall = call

            call.execute().use { response ->
                val body = response.body?.string() ?: ""

                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        Exception("Ошибка HTTP ${response.code}: $body")
                    )
                }

                val json = JSONObject(body)
                val choices = json.optJSONArray("choices")
                if (choices == null || choices.length() == 0) {
                    return@withContext Result.failure(Exception("Пустой ответ от модели"))
                }

                val content = choices.getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")

                val processed = if (jsonMode) AiManager.extractStrictJson(content) else AiManager.stripReasoning(content)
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
