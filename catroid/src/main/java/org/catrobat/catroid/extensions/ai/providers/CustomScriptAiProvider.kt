package org.catrobat.catroid.extensions.ai.providers

import android.content.Context
import org.catrobat.catroid.extensions.ai.AiManager
import org.catrobat.catroid.extensions.ai.AiProvider
import org.catrobat.catroid.extensions.ai.headless.HeadlessScriptRunner

class CustomScriptAiProvider(private val context: Context) : AiProvider {

    @Volatile
    private var isCancelled = false

    override suspend fun generate(
        systemPrompt: String,
        userPrompt: String,
        jsonMode: Boolean
    ): Result<String> {
        isCancelled = false
        return try {
            val sprite = HeadlessScriptRunner.loadOrCreateAiSprite(context.filesDir)

            val rawResult = HeadlessScriptRunner.executeAiScript(
                context = context, // <-- передаем context
                sprite = sprite,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt
            )

            if (isCancelled) {
                return Result.failure(Exception("Запрос был отменен пользователем"))
            }

            if (rawResult.isBlank()) {
                return Result.failure(
                    Exception("Переменная AI_RESPONSE пуста! Убедитесь, что ваш скрипт записывает ответ в переменную AI_RESPONSE.")
                )
            }

            Result.success(AiManager.extractStrictJson(rawResult))
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    override fun cancel() {
        isCancelled = true
    }
}
