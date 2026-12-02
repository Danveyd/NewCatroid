package org.catrobat.catroid.extensions

import android.util.Log
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.scenes.scene2d.Action
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.catrobat.catroid.content.Scope
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.UserVariable

class DynamicExtensionAction(
    private val extensionId: String,
    private val methodName: String,
    private val isAsync: Boolean,
    private val paramMetas: List<ParamMeta>,
    private val formulaArguments: List<Formula>,
    private val outputVariable: UserVariable? = null
) : Action() {

    var scope: Scope? = null

    private var isStarted = false
    @Volatile private var isCompleted = false
    private var activeJob: Job? = null

    companion object {
        private const val TAG = "DynamicAction"
        private val extensionIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    override fun act(delta: Float): Boolean {
        val currentScope = scope ?: run {
            Log.e(TAG, "Scope is null for $extensionId.$methodName! Execution skipped.")
            return true
        }

        if (!isStarted) {
            isStarted = true

            val evaluatedArgs = evaluateArguments(currentScope)

            if (isAsync) {
                activeJob = extensionIoScope.launch {
                    try {
                        Log.i(TAG, "[$extensionId] Асинхронный вызов $methodName(args = $evaluatedArgs)")
                        val result = ExtensionRuntime.invokeMethod(extensionId, methodName, evaluatedArgs)

                        postToEngineThread {
                            applyResult(result)
                            isCompleted = true
                        }
                    } catch (e: Throwable) {
                        Log.e(TAG, "Ошибка асинхронного выполнения $extensionId.$methodName", e)
                        postToEngineThread {
                            isCompleted = true
                        }
                    }
                }
                return false
            } else {
                try {
                    Log.i(TAG, "[$extensionId] Синхронный вызов $methodName(args = $evaluatedArgs)")
                    val result = ExtensionRuntime.invokeMethod(extensionId, methodName, evaluatedArgs)
                    applyResult(result)
                } catch (e: Throwable) {
                    Log.e(TAG, "Ошибка выполнения $extensionId.$methodName", e)
                }
                isCompleted = true
                return true
            }
        }

        return isCompleted
    }

    private fun postToEngineThread(runnable: () -> Unit) {
        val app = Gdx.app
        if (app != null) {
            app.postRunnable(runnable)
        } else {
            runnable()
        }
    }

    private fun evaluateArguments(currentScope: Scope): List<Any?> {
        val evaluatedArgs = mutableListOf<Any?>()
        for (i in paramMetas.indices) {
            val meta = paramMetas[i]
            val evaluated: Any? = when (meta.type) {
                ParamType.VARIABLE -> outputVariable?.value ?: ""
                ParamType.NUMBER -> formulaArguments[i].interpretDouble(currentScope)
                ParamType.STRING -> formulaArguments[i].interpretString(currentScope)
            }
            evaluatedArgs.add(evaluated)
        }
        return evaluatedArgs
    }

    private fun applyResult(result: Any?) {
        if (outputVariable != null && result != null && result != Unit) {
            outputVariable.value = result
            Log.i(TAG, "Результат сохранен в переменную '${outputVariable.name}': $result")
        }
    }

    override fun restart() {
        super.restart()
        activeJob?.cancel()
        activeJob = null
        isStarted = false
        isCompleted = false
    }

    override fun reset() {
        super.reset()
        restart()
    }
}
