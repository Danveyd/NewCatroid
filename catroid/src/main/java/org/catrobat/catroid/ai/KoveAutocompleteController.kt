package org.catrobat.catroid.ai

import android.util.Log
import kotlinx.coroutines.*
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.ai.ui.KoveSuggestionBrick
import org.catrobat.catroid.ai.ui.KoveThinkingBrick
import org.catrobat.catroid.content.Script
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.bricks.Brick
import org.catrobat.catroid.content.bricks.CompositeBrick
import org.catrobat.catroid.content.bricks.EndBrick
import org.catrobat.catroid.content.bricks.FormulaBrick
import org.catrobat.catroid.content.bricks.IfLogicBeginBrick
import org.catrobat.catroid.content.bricks.TryCatchFinallyBrick
import org.catrobat.catroid.ui.recyclerview.adapter.BrickAdapter
import kotlin.coroutines.coroutineContext

class KoveAutocompleteController private constructor() {

    companion object {
        private const val TAG = "KOVE_CONTROLLER"
        private var instance: KoveAutocompleteController? = null

        @JvmStatic
        fun getInstance(): KoveAutocompleteController {
            if (instance == null) {
                instance = KoveAutocompleteController()
            }
            return instance!!
        }
    }

    private var activeSprite: Sprite? = null
    private var activeScript: Script? = null
    private var adapter: BrickAdapter? = null
    private var selectedIndex: Int = -1

    private var autocompleteJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var currentSuggestionBrick: KoveSuggestionBrick? = null
    private var currentThinkingBrick: KoveThinkingBrick? = null
    private var lastSuggestedDsl: String = ""

    private var targetBrick: Brick? = null
    private var targetBrickList: MutableList<Brick>? = null
    private var alternativeVariantIndex: Int = 0

    fun triggerAutocomplete(
        sprite: Sprite,
        script: Script,
        brickIndex: Int,
        adapter: BrickAdapter,
        delayMs: Long = 220L,
        clickedBrick: Brick? = null
    ) {
        if (!KoveManager.isKoveEnabledAndReady(CatroidApplication.getAppContext())) {
            cancelActiveJob()
            dismissSuggestions()
            return
        }

        if (clickedBrick is EndBrick) return

        if (clickedBrick?.javaClass?.simpleName == "NoteBrick" && clickedBrick is FormulaBrick) {
            val noteText = clickedBrick.allFormulaFieldsWithFormulas
                ?.get(Brick.BrickField.NOTE)?.formulaTree?.value?.trim('"', '\'', ' ')
            if (noteText.isNullOrEmpty()) return
        }

        cancelActiveJob()
        purgeAllKoveBricks(sprite)
        currentThinkingBrick = null
        currentSuggestionBrick = null

        this.activeSprite = sprite
        this.activeScript = script
        this.adapter = adapter
        this.selectedIndex = brickIndex
        this.targetBrick = clickedBrick
        this.alternativeVariantIndex = 0

        this.targetBrickList = when {
            clickedBrick is CompositeBrick && clickedBrick.nestedBricks.none { !it.isPhantom } ->
                clickedBrick.nestedBricks as? MutableList<Brick> ?: script.brickList
            clickedBrick != null ->
                findContainingList(script, clickedBrick) ?: script.brickList
            else -> script.brickList
        }

        autocompleteJob = scope.launch {
            if (delayMs > 0) delay(delayMs)
            if (!isActive) return@launch

            purgeAllKoveBricks(sprite)

            val list = targetBrickList ?: script.brickList
            val thinkingBrick = KoveThinkingBrick(script)
            currentThinkingBrick = thinkingBrick

            val insertPos = computeInsertPos(list, targetBrick, selectedIndex)
            list.add(insertPos, thinkingBrick)
            adapter.updateItems(sprite)

            triggerInference(isAlternative = false)
        }
    }

    fun regenerateSuggestion() {
        if (!KoveManager.isKoveEnabledAndReady(CatroidApplication.getAppContext())) return

        val sprite = activeSprite ?: return
        val script = activeScript ?: return
        val currentAdapter = adapter ?: return
        val savedTarget = targetBrick
        val savedTargetList = targetBrickList

        cancelActiveJob()
        purgeAllKoveBricks(sprite)
        currentThinkingBrick = null
        currentSuggestionBrick = null

        this.targetBrick = savedTarget
        this.targetBrickList = savedTargetList ?: if (savedTarget != null) findContainingList(script, savedTarget) else script.brickList
        alternativeVariantIndex = if (alternativeVariantIndex == 1) 2 else 1

        autocompleteJob = scope.launch {
            val list = targetBrickList ?: script.brickList
            val thinkingBrick = KoveThinkingBrick(script)
            currentThinkingBrick = thinkingBrick

            val insertPos = computeInsertPos(list, targetBrick, selectedIndex)
            list.add(insertPos, thinkingBrick)
            currentAdapter.updateItems(sprite)

            triggerInference(isAlternative = true)
        }
    }

    private fun computeInsertPos(list: List<Brick>, target: Brick?, fallbackIdx: Int): Int {
        if (target == null) return (fallbackIdx + 1).coerceIn(0, list.size)
        if (target is CompositeBrick && list === target.nestedBricks) {
            return 0
        }
        val idx = list.indexOf(target)
        return if (idx != -1) (idx + 1).coerceIn(0, list.size) else list.size
    }

    private fun purgeAllKoveBricks(sprite: Sprite): Boolean {
        var removedAny = false

        fun cleanList(list: MutableList<Brick>?) {
            if (list == null) return
            val it = list.iterator()
            while (it.hasNext()) {
                val b = it.next()
                if (b is KoveThinkingBrick || b is KoveSuggestionBrick) {
                    if (b is KoveSuggestionBrick) b.detachPreviewViews()
                    it.remove()
                    removedAny = true
                } else if (b is CompositeBrick) {
                    cleanList(b.nestedBricks as? MutableList<Brick>)
                    if (b.hasSecondaryList()) {
                        cleanList(b.secondaryNestedBricks as? MutableList<Brick>)
                    }
                    if (b is IfLogicBeginBrick) {
                        for (br in b.elseIfBranches) {
                            cleanList(br.branchBricks as? MutableList<Brick>)
                        }
                    }
                    if (b is TryCatchFinallyBrick) {
                        cleanList(b.thirdNestedBricks as? MutableList<Brick>)
                    }
                }
            }
        }

        for (sc in sprite.scriptList) {
            cleanList(sc.brickList)
        }
        return removedAny
    }

    private fun findContainingList(script: Script, target: Brick): MutableList<Brick>? {
        if (script.brickList.contains(target)) return script.brickList

        fun searchInComposite(composite: CompositeBrick): MutableList<Brick>? {
            val nested = composite.nestedBricks as? MutableList<Brick>
            if (nested != null) {
                if (nested.contains(target)) return nested
                for (b in nested) {
                    if (b is CompositeBrick) searchInComposite(b)?.let { return it }
                }
            }

            if (composite.hasSecondaryList()) {
                val secondary = composite.secondaryNestedBricks as? MutableList<Brick>
                if (secondary != null) {
                    if (secondary.contains(target)) return secondary
                    for (b in secondary) {
                        if (b is CompositeBrick) searchInComposite(b)?.let { return it }
                    }
                }
            }

            if (composite is IfLogicBeginBrick) {
                for (branch in composite.elseIfBranches) {
                    val branchList = branch.branchBricks as? MutableList<Brick>
                    if (branchList != null) {
                        if (branchList.contains(target)) return branchList
                        for (b in branchList) {
                            if (b is CompositeBrick) searchInComposite(b)?.let { return it }
                        }
                    }
                }
            }

            if (composite is TryCatchFinallyBrick) {
                val third = composite.thirdNestedBricks as? MutableList<Brick>
                if (third != null) {
                    if (third.contains(target)) return third
                    for (b in third) {
                        if (b is CompositeBrick) searchInComposite(b)?.let { return it }
                    }
                }
            }

            return null
        }

        for (brick in script.brickList) {
            if (brick is CompositeBrick) searchInComposite(brick)?.let { return it }
        }
        return null
    }

    private data class ProcessedDslResult(
        val dsl: String,
        val offsetFromCursor: Int
    )

    private suspend fun triggerInference(isAlternative: Boolean) {
        val sprite = activeSprite ?: return
        val script = activeScript ?: return
        val currentAdapter = adapter ?: return

        try {
            var currentVariant = if (isAlternative) alternativeVariantIndex else 0

            var (prefix, suffix) = withContext(Dispatchers.Default) {
                KoveContextGenerator.generateContext(sprite, script, targetBrick, selectedIndex, currentVariant)
            }

            if (!coroutineContext.isActive) return

            val targetTemperature = if (isAlternative) 0.32f else 0.15f
            Log.d(TAG, "Inference started (targetBrick=${targetBrick?.javaClass?.simpleName}, temp=$targetTemperature)")

            var resultRaw = withContext(Dispatchers.Default) {
                KoveManager.getAutocompleteSuggestion(prefix, suffix, targetTemperature)
            }

            if (!coroutineContext.isActive) return

            var processedResult = processModelOutput(resultRaw, suffix)

            if (isAlternative && processedResult.dsl.isNotEmpty() && processedResult.dsl == lastSuggestedDsl) {
                currentVariant = if (currentVariant == 1) 2 else 1
                val newContext = withContext(Dispatchers.Default) {
                    KoveContextGenerator.generateContext(sprite, script, targetBrick, selectedIndex, currentVariant)
                }
                prefix = newContext.first
                suffix = newContext.second

                resultRaw = withContext(Dispatchers.Default) {
                    KoveManager.getAutocompleteSuggestion(prefix, suffix, 0.38f)
                }
                if (!coroutineContext.isActive) return
                processedResult = processModelOutput(resultRaw, suffix)
            }

            Log.i("KOVE_DEBUG", "==================== KOVE RAW OUTPUT ====================\n$resultRaw")
            Log.i("KOVE_DEBUG", "==================== KOVE CLEANED DSL ====================\n${processedResult.dsl}")

            if (processedResult.dsl.isEmpty() || processedResult.dsl.startsWith("ERROR")) {
                removeThinkingIndicator()
                return
            }

            val newBricks = withContext(Dispatchers.Default) {
                val lexer = KoveLexer(processedResult.dsl)
                val tokens = lexer.tokenize()
                val parser = KoveParser(tokens)
                val parsedBricks = parser.parseBricks()
                KoveModelConverter.buildBricks(parsedBricks, sprite)
            }

            if (!coroutineContext.isActive || newBricks.isEmpty()) {
                removeThinkingIndicator()
                return
            }

            lastSuggestedDsl = processedResult.dsl

            purgeAllKoveBricks(sprite)
            currentThinkingBrick = null

            val list = targetBrickList ?: script.brickList
            val basePos = computeInsertPos(list, targetBrick, selectedIndex)
            val targetPos = (basePos + processedResult.offsetFromCursor).coerceIn(0, list.size)

            val suggestionBrick = KoveSuggestionBrick(newBricks, script)
            currentSuggestionBrick = suggestionBrick
            list.add(targetPos, suggestionBrick)

            currentAdapter.updateItems(sprite)
        } catch (e: Exception) {
            Log.e(TAG, "Error in autocomplete pipeline", e)
            removeThinkingIndicator()
        }
    }

    private fun processModelOutput(raw: String, suffix: String): ProcessedDslResult {
        var clean = raw

        val stopMarkers = listOf(
            "<|fim_prefix|>", "<|fim_suffix|>", "<|fim_middle|>", "<|endoftext|>",
            "<|file_sep|>", "<|im_start|>", "<|im_end|>", "@Sprite",
            "@StartScript", "@When", "@BroadcastScript", "class ", "def ", "# Scene:"
        )
        for (marker in stopMarkers) {
            if (clean.contains(marker)) {
                clean = clean.substringBefore(marker)
            }
        }

        val validLines = mutableListOf<String>()
        var lastAddedTrimmed = ""

        for (line in clean.lines()) {
            var trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("#") || trimmed == "pass") continue
            if (trimmed.startsWith("def ") || trimmed.startsWith("@") || trimmed.startsWith("class ")) continue
            if (trimmed.contains("var(var(")) continue
            if (trimmed == lastAddedTrimmed) continue

            var inStr = false
            var esc = false
            var openParens = 0
            for (ch in trimmed) {
                if (inStr) {
                    if (esc) esc = false
                    else if (ch == '\\') esc = true
                    else if (ch == '"') inStr = false
                } else {
                    when (ch) {
                        '"' -> inStr = true
                        '(' -> openParens++
                        ')' -> openParens--
                    }
                }
            }
            if (inStr || openParens < 0) continue
            if (openParens > 0) {
                trimmed += ")".repeat(openParens)
            }

            lastAddedTrimmed = trimmed
            val leadingSpaces = line.takeWhile { it == ' ' }
            validLines.add(leadingSpaces + trimmed)
        }

        if (validLines.isEmpty()) return ProcessedDslResult("", 0)

        val minIndent = validLines.minOfOrNull { line ->
            line.indexOfFirst { it != ' ' }.let { if (it == -1) 0 else it }
        } ?: 0

        val normalizedLines = validLines.map { line ->
            if (line.length >= minIndent) line.substring(minIndent) else line.trimStart()
        }

        val suffixLines = suffix.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("@") && it != "pass" }

        var leadingSuffixMatches = 0
        while (leadingSuffixMatches < suffixLines.size &&
            leadingSuffixMatches < normalizedLines.size &&
            isDslLineMatching(normalizedLines[leadingSuffixMatches], suffixLines[leadingSuffixMatches])
        ) {
            leadingSuffixMatches++
        }

        var linesToKeep = if (leadingSuffixMatches > 0) normalizedLines.drop(leadingSuffixMatches) else normalizedLines

        if (suffixLines.isNotEmpty() && linesToKeep.isNotEmpty()) {
            val firstTargetSuffix = suffixLines[0]
            val trailingSuffixIdx = linesToKeep.indexOfFirst { isDslLineMatching(it, firstTargetSuffix) }
            if (trailingSuffixIdx != -1) {
                linesToKeep = linesToKeep.take(trailingSuffixIdx)
            }
        }

        if (linesToKeep.isEmpty()) return ProcessedDslResult("", 0)
        return ProcessedDslResult(linesToKeep.joinToString("\n"), leadingSuffixMatches)
    }

    private fun isDslLineMatching(lineA: String, lineB: String): Boolean {
        val a = lineA.trim().replace(" ", "").lowercase()
        val b = lineB.trim().replace(" ", "").lowercase()
        if (a == b) return true

        val funcA = a.substringBefore("(")
        val funcB = b.substringBefore("(")
        if (funcA.isNotEmpty() && funcA == funcB) {
            if (a.contains("()") && b.contains("()")) return true
        }
        return false
    }

    private fun removeThinkingIndicator() {
        val sprite = activeSprite ?: return
        currentThinkingBrick = null
        if (purgeAllKoveBricks(sprite)) {
            adapter?.updateItems(sprite)
        }
    }

    fun acceptSuggestions() {
        val sprite = activeSprite ?: return
        val script = activeScript ?: return
        val suggestion = currentSuggestionBrick ?: return
        val list = targetBrickList ?: script.brickList
        val project = org.catrobat.catroid.ProjectManager.getInstance().currentProject

        suggestion.detachPreviewViews()

        val insertPos = list.indexOf(suggestion)
        val acceptedList = ArrayList(suggestion.suggestedBricks)

        purgeAllKoveBricks(sprite)

        val safePos = if (insertPos != -1) insertPos.coerceIn(0, list.size) else list.size
        list.addAll(safePos, acceptedList)

        val containerParent = if (targetBrick is CompositeBrick && list === (targetBrick as CompositeBrick).nestedBricks) {
            targetBrick
        } else {
            targetBrick?.parent ?: script.scriptBrick
        }
        for (b in acceptedList) {
            b.parent = containerParent
        }

        if (project != null) {
            KoveModelConverter.registerNewEntities(acceptedList, sprite, project)
        }

        currentSuggestionBrick = null
        currentThinkingBrick = null
        targetBrick = null
        targetBrickList = null
        adapter?.updateItems(sprite)
        adapter?.highlightMaterializedBricks(acceptedList)
        cancelActiveJob()
    }

    fun dismissSuggestions() {
        val sprite = activeSprite ?: return
        currentThinkingBrick = null
        currentSuggestionBrick = null
        targetBrick = null
        targetBrickList = null

        if (purgeAllKoveBricks(sprite)) {
            adapter?.updateItems(sprite)
        }
    }

    fun cancelActiveJob() {
        autocompleteJob?.cancel()
        autocompleteJob = null
    }
}
