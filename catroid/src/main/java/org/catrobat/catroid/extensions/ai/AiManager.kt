package org.catrobat.catroid.extensions.ai

import android.content.Context
import android.preference.PreferenceManager
import android.util.Log
import org.catrobat.catroid.extensions.ai.providers.GeminiProvider
import org.catrobat.catroid.extensions.ai.providers.OpenAiCompatibleProvider
import org.catrobat.catroid.extensions.ai.providers.PollinationsProvider
import org.json.JSONObject

object AiManager {

    const val TAG = "ExtensionAi"

    const val PREF_AI_PROVIDER = "pref_ai_provider"
    const val PREF_AI_BASE_URL = "pref_ai_base_url"
    const val PREF_AI_API_KEY = "pref_ai_api_key"
    const val PREF_AI_MODEL = "pref_ai_model"

    @Volatile
    private var activeProvider: AiProvider? = null

    fun getActiveProvider(context: Context): AiProvider {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val providerTypeStr = prefs.getString(PREF_AI_PROVIDER, AiProviderType.POLLINATIONS.name) ?: AiProviderType.POLLINATIONS.name
        val type = AiProviderType.fromString(providerTypeStr)

        val baseUrl = prefs.getString(PREF_AI_BASE_URL, type.defaultBaseUrl)?.trim() ?: type.defaultBaseUrl
        val apiKey = prefs.getString(PREF_AI_API_KEY, "")?.trim() ?: ""
        val model = prefs.getString(PREF_AI_MODEL, type.defaultModel)?.trim() ?: type.defaultModel

        val provider = when (type) {
            AiProviderType.GEMINI -> GeminiProvider(baseUrl, apiKey, model)
            AiProviderType.POLLINATIONS -> PollinationsProvider(baseUrl, apiKey, model)
            AiProviderType.CUSTOM_SCRIPT -> org.catrobat.catroid.extensions.ai.providers.CustomScriptAiProvider(context)
            else -> OpenAiCompatibleProvider(baseUrl, apiKey, model)
        }

        activeProvider = provider
        return provider
    }

    fun cancelActiveCall() {
        activeProvider?.cancel()
        activeProvider = null
    }

    suspend fun generate(
        context: Context,
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean = false
    ): Result<String> {
        return getActiveProvider(context).generate(systemPrompt, userPrompt, jsonMode = jsonMode)
    }

    fun stripReasoning(raw: String): String {
        return raw.replace(Regex("<think>[\\s\\S]*?</think>"), "").trim()
    }

    fun extractStrictJson(raw: String): String {
        var clean = stripReasoning(raw)

        if (clean.startsWith("{") && clean.contains("\"choices\"")) {
            try {
                val jsonResponse = JSONObject(clean)
                clean = jsonResponse.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
            } catch (ignored: Exception) {}
        }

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

    fun logLarge(tag: String, text: String) {
        val maxLogSize = 3000
        for (i in 0..text.length / maxLogSize) {
            val start = i * maxLogSize
            var end = (i + 1) * maxLogSize
            end = if (end > text.length) text.length else end
            if (start < end) {
                Log.i(tag, text.substring(start, end))
            }
        }
    }
}
