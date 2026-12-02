package org.catrobat.catroid.extensions.ai

enum class AiProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val helpUrl: String
) {
    POLLINATIONS(
        displayName = "Pollinations.ai (Бесплатно)",
        defaultBaseUrl = "https://gen.pollinations.ai/v1",
        defaultModel = "deepseek-pro",
        helpUrl = "https://enter.pollinations.ai/keys"
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultModel = "gemini-3.1-flash-lite",
        helpUrl = "https://aistudio.google.com/app/apikey"
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        helpUrl = "https://platform.deepseek.com/api_keys"
    ),
    GROQ(
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        helpUrl = "https://console.groq.com/keys"
    ),
    OPENAI(
        displayName = "OpenAI (ChatGPT)",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        helpUrl = "https://platform.openai.com/api-keys"
    ),
    OPENAI_COMPATIBLE(
        displayName = "Кастомный (OpenAI-compatible / Ollama)",
        defaultBaseUrl = "http://localhost:11434/v1",
        defaultModel = "qwen2.5-coder",
        helpUrl = ""
    ),
    CUSTOM_SCRIPT(
        displayName = "Кастомный скрипт (Блоки NewCatroid)",
        defaultBaseUrl = "",
        defaultModel = "",
        helpUrl = ""
    );

    companion object {
        fun fromString(value: String): AiProviderType {
            return values().firstOrNull { it.name.equals(value, ignoreCase = true) } ?: POLLINATIONS
        }
    }
}

interface AiProvider {
    suspend fun generate(
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean = true
    ): Result<String>

    fun cancel()
}
