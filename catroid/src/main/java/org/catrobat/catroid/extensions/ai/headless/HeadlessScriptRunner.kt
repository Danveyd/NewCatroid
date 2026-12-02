package org.catrobat.catroid.extensions.ai.headless

import android.content.Context
import android.util.Log
import com.thoughtworks.xstream.XStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.content.ActionFactory
import org.catrobat.catroid.content.Look
import org.catrobat.catroid.content.PenConfiguration
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.content.Script
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.actions.ScriptSequenceAction
import org.catrobat.catroid.content.bricks.Brick
import org.catrobat.catroid.content.bricks.FormulaBrick
import org.catrobat.catroid.formulaeditor.UserVariable
import java.io.File
import java.lang.reflect.Modifier

object HeadlessScriptRunner {

    private const val TAG = "HeadlessScriptRunner"

    fun getGlobalAiSpriteFile(filesDir: File): File {
        val dir = File(filesDir, "global_ai")
        dir.mkdirs()
        return File(dir, "ai_provider_sprite.xml")
    }

    fun loadOrCreateAiSprite(filesDir: File): Sprite {
        val file = getGlobalAiSpriteFile(filesDir)
        if (file.exists()) {
            try {
                val xstream = createSafeXStream()
                val obj = xstream.fromXML(file)
                if (obj is Sprite) {
                    prepareSpriteAfterDeserialization(obj)
                    return obj
                }
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка загрузки ai_provider_sprite.xml, создаем заново", e)
            }
        }

        val sprite = Sprite("GLOBAL_AI_PROVIDER")
        prepareSpriteAfterDeserialization(sprite)
        saveAiSprite(filesDir, sprite)
        return sprite
    }

    fun saveAiSprite(filesDir: File, sprite: Sprite) {
        try {
            sanitizeUserData(sprite)
            val file = getGlobalAiSpriteFile(filesDir)
            val xstream = createSafeXStream()
            file.writeText(xstream.toXML(sprite))
            Log.i(TAG, "ai_provider_sprite.xml успешно сохранен (${file.length()} байт)")
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка сохранения ai_provider_sprite.xml", e)
        }
    }

    fun prepareSpriteAfterDeserialization(sprite: Sprite) {
        if (sprite.actionFactory == null) {
            sprite.actionFactory = ActionFactory()
        }
        if (sprite.look == null) {
            sprite.look = Look(sprite)
        }
        if (sprite.penConfiguration == null) {
            sprite.penConfiguration = PenConfiguration()
        }

        ensureAiVariables(sprite)
        sanitizeUserData(sprite)
        restoreAllBricks(sprite)
    }

    fun sanitizeUserData(sprite: Sprite) {
        for (v in sprite.userVariables) {
            if (v.value == null) {
                v.value = ""
            }
        }
        for (list in sprite.userLists) {
            try {
                val listField = list.javaClass.getDeclaredField("list")
                listField.isAccessible = true
                if (listField.get(list) == null) {
                    listField.set(list, arrayListOf<Any>())
                }
            } catch (ignored: Exception) {}
        }
    }

    fun ensureAiVariables(sprite: Sprite) {
        val requiredVars = listOf("AI_SYSTEM_PROMPT", "AI_PROMPT", "AI_RESPONSE")
        for (vName in requiredVars) {
            val existing = sprite.userVariables.firstOrNull { it.name.equals(vName, ignoreCase = true) }
            if (existing == null) {
                val newVar = UserVariable(vName)
                newVar.value = ""
                sprite.userVariables.add(newVar)
            } else if (existing.value == null) {
                existing.value = ""
            }
        }
    }

    private fun restoreAllBricks(sprite: Sprite) {
        for (script in sprite.scriptList) {
            val bricks: List<Brick> = try {
                val method = script.javaClass.getMethod("getBrickList")
                @Suppress("UNCHECKED_CAST")
                method.invoke(script) as? List<Brick> ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }

            for (brick in bricks) {
                restoreSingleBrick(brick)
            }
        }
    }

    private fun restoreSingleBrick(brick: Brick) {
        var clazz: Class<*>? = brick.javaClass
        while (clazz != null && clazz != Any::class.java) {
            for (field in clazz.declaredFields) {
                if (Modifier.isTransient(field.modifiers)) {
                    field.isAccessible = true
                    try {
                        val currentVal = field.get(brick)
                        if (currentVal == null) {
                            if (com.google.common.collect.BiMap::class.java.isAssignableFrom(field.type)) {
                                field.set(brick, com.google.common.collect.HashBiMap.create<Any, Any>())
                            } else if (java.util.Map::class.java.isAssignableFrom(field.type)) {
                                field.set(brick, java.util.concurrent.ConcurrentHashMap<Any, Any>())
                            } else if (java.util.List::class.java.isAssignableFrom(field.type)) {
                                field.set(brick, java.util.ArrayList<Any>())
                            }
                        }
                    } catch (ignored: Exception) {}
                }
            }
            clazz = clazz.superclass
        }

        if (brick is FormulaBrick) {
            restoreBrickFieldMappings(brick)
        }
    }

    private fun restoreBrickFieldMappings(targetBrick: FormulaBrick) {
        var bimapField: java.lang.reflect.Field? = null
        var c: Class<*>? = targetBrick.javaClass
        while (c != null && c != Any::class.java) {
            try {
                val f = c.getDeclaredField("brickFieldToTextViewIdMap")
                f.isAccessible = true
                bimapField = f
                break
            } catch (ignored: Exception) {
                c = c.superclass
            }
        }

        if (bimapField == null) return

        @Suppress("UNCHECKED_CAST")
        var targetMap = bimapField.get(targetBrick) as? com.google.common.collect.BiMap<Any, Any>

        if (targetMap == null) {
            targetMap = com.google.common.collect.HashBiMap.create()
            bimapField.set(targetBrick, targetMap)
        }

        if (targetMap?.isEmpty() == true) {
            try {
                val constructor = targetBrick.javaClass.getDeclaredConstructor().apply {
                    isAccessible = true
                }
                val freshInstance = constructor.newInstance()
                @Suppress("UNCHECKED_CAST")
                val sourceMap = bimapField.get(freshInstance) as? com.google.common.collect.BiMap<Any, Any>
                if (sourceMap != null && !sourceMap.isEmpty()) {
                    targetMap?.putAll(sourceMap)
                }
            } catch (ignored: Throwable) {}
        }
    }

    private fun createSafeXStream(): XStream {
        val xstream = XStream()
        xstream.ignoreUnknownElements()
        xstream.omitField(java.util.concurrent.ConcurrentHashMap::class.java, "segments")
        xstream.omitField(java.util.concurrent.ConcurrentHashMap::class.java, "segmentMask")
        xstream.omitField(java.util.concurrent.ConcurrentHashMap::class.java, "segmentShift")
        return xstream
    }

    suspend fun executeAiScript(
        context: Context,
        sprite: Sprite,
        systemPrompt: String,
        userPrompt: String,
        timeoutMs: Long = 120_000L
    ): String = withContext(Dispatchers.Default) {
        Log.i(TAG, "============= ЗАПУСК СКРИПТА ИИ ПРОВАЙДЕРА =============")
        prepareSpriteAfterDeserialization(sprite)

        val currentProject = ProjectManager.getInstance().currentProject ?: Project(context, "GLOBAL_AI_TEMP").apply {
            val aiProjectDir = File(context.filesDir, "global_ai_project").apply { mkdirs() }
            try {
                val dirField = this.javaClass.getDeclaredField("directory")
                dirField.isAccessible = true
                dirField.set(this, aiProjectDir)
            } catch (ignored: Exception) {}
        }

        fun setVariableValue(name: String, value: String) {
            val spriteVar = sprite.userVariables.firstOrNull { it.name.equals(name, ignoreCase = true) }
            if (spriteVar != null) spriteVar.value = value

            val projVar = currentProject.userVariables.firstOrNull { it.name.equals(name, ignoreCase = true) }
            if (projVar != null) projVar.value = value
        }

        setVariableValue("AI_SYSTEM_PROMPT", systemPrompt)
        setVariableValue("AI_PROMPT", userPrompt)
        setVariableValue("AI_RESPONSE", "")

        Log.i(TAG, "Входные переменные инициализированы. Скриптов в спрайте: ${sprite.scriptList.size}")

        for ((scriptIdx, script) in sprite.scriptList.withIndex()) {
            val brickList: List<Brick> = script.brickList ?: continue
            if (brickList.isEmpty()) {
                Log.w(TAG, "Скрипт #$scriptIdx пуст, пропускаем")
                continue
            }

            Log.i(TAG, "Подготовка скрипта #$scriptIdx (${script.javaClass.simpleName}), кирпичиков: ${brickList.size}")

            val sequence = ScriptSequenceAction(script)

            sequence.actor = sprite.look

            val scope = Scope(currentProject, sprite, sequence)

            for (brick in brickList) {
                if (!brick.isCommentedOut) {
                    try {
                        brick.addActionToSequence(sprite, sequence)
                    } catch (e: Throwable) {
                        Log.e(TAG, "Ошибка добавления экшена для ${brick.javaClass.simpleName}", e)
                    }
                }
            }

            sequence.setActor(sprite.look)

            Log.i(TAG, "Запуск выполнения цепочки из ${sequence.actions.size} действий...")

            var elapsed = 0L
            val stepDelta = 0.016f

            while (!sequence.act(stepDelta)) {
                delay(16)
                elapsed += 16

                if (elapsed % 3000L == 0L) {
                    val currentResp = getResultVariable(sprite, currentProject)
                    Log.d(TAG, "Выполнение... прошло ${elapsed / 1000} сек. Текущее значение ответа: '$currentResp'")
                }

                if (elapsed >= timeoutMs) {
                    Log.e(TAG, "Таймаут выполнения скрипта ИИ (${timeoutMs / 1000} сек)")
                    throw RuntimeException("Таймаут выполнения скрипта ИИ (${timeoutMs / 1000} сек)")
                }
            }
            Log.i(TAG, "Скрипт #$scriptIdx успешно завершил выполнение за ${elapsed}ms")
        }

        val finalResponse = getResultVariable(sprite, currentProject)
        Log.i(TAG, "============= ЗАВЕРШЕНИЕ: Итоговый ответ AI_RESPONSE =============\n$finalResponse")
        return@withContext finalResponse
    }

    private fun getResultVariable(sprite: Sprite, project: Project): String {
        val spriteVar = sprite.userVariables.firstOrNull { it.name.equals("AI_RESPONSE", ignoreCase = true) }
        val projVar = project.userVariables.firstOrNull { it.name.equals("AI_RESPONSE", ignoreCase = true) }
        val value = spriteVar?.value ?: projVar?.value ?: ""
        return value.toString().trim()
    }
}
