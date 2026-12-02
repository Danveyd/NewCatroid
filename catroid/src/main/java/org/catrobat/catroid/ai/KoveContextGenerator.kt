package org.catrobat.catroid.ai

import org.catrobat.catroid.ProjectManager
import org.catrobat.catroid.common.LookData
import org.catrobat.catroid.common.SoundInfo
import org.catrobat.catroid.content.Project
import org.catrobat.catroid.content.Scene
import org.catrobat.catroid.content.Script
import org.catrobat.catroid.content.Sprite
import org.catrobat.catroid.content.bricks.Brick
import org.catrobat.catroid.content.bricks.CompositeBrick
import org.catrobat.catroid.content.bricks.FormulaBrick
import org.catrobat.catroid.content.bricks.IfLogicBeginBrick
import org.catrobat.catroid.content.bricks.TryCatchFinallyBrick
import org.catrobat.catroid.formulaeditor.Formula
import org.catrobat.catroid.formulaeditor.FormulaElement
import org.catrobat.catroid.formulaeditor.UserList
import org.catrobat.catroid.formulaeditor.UserVariable
import java.io.File
import java.lang.reflect.Modifier

object KoveContextGenerator {

    private class TraversalState(
        val targetBrick: Brick?,
        var isPastCursor: Boolean = false
    )

    private val ignoredPrimitiveFields = setOf(
        "serialVersionUID", "view", "checkbox", "spinner", "parent", "endBrick",
        "loopBricks", "nestedBricks", "secondaryNestedBricks", "thirdNestedBricks",
        "elseIfBranches", "tryBricks", "catchBricks", "finallyBricks",
        "posX", "posY", "scriptId", "scriptBrick", "commentedOut",
        "TAG", "CREATOR", "viewResource", "isCommentedOut", "isPhantom"
    )

    private const val MAX_PREFIX_BODY_LINES = 16
    private const val MAX_SUFFIX_BODY_LINES = 6
    private const val MAX_STRING_LITERAL_LEN = 64
    private const val MAX_NOTE_LEN = 240

    fun generateContext(
        activeSprite: Sprite,
        activeScript: Script,
        targetBrick: Brick?,
        cursorBrickIndex: Int,
        variantIndex: Int = 0
    ): Pair<String, String> {
        KoveDslRegistry.ensureLoaded()

        val headerBuilder = StringBuilder()
        val prefixBodyBuilder = StringBuilder()
        val suffixBodyBuilder = StringBuilder()

        val project: Project? = ProjectManager.getInstance().currentProject
        val currentScene: Scene? = ProjectManager.getInstance().currentlyEditedScene

        val sceneName = currentScene?.name ?: "DefaultScene"
        val spriteNames = (currentScene?.spriteList ?: listOf(activeSprite)).map { it.name }.take(15)
        val globalVars = (project?.userVariables?.map { it.name } ?: emptyList()).take(15)
        val localVars = activeSprite.userVariables.map { it.name }.take(15)
        val allLists = ((project?.userLists?.map { it.name } ?: emptyList()) + activeSprite.userLists.map { it.name }).distinct().take(15)
        val looks = activeSprite.lookList.map { it.name }.take(15)
        val sounds = activeSprite.soundList.map { it.name }.take(15)

        val projectFiles = try {
            val filesDir = project?.directory?.let { File(it, "files") }
            if (filesDir != null && filesDir.isDirectory) {
                filesDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted()?.take(15) ?: emptyList()
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        headerBuilder.append("# Scene: $sceneName | Sprite: ${activeSprite.name}\n")
        headerBuilder.append("# Sprites: ${formatCompactList(spriteNames)}\n")
        headerBuilder.append("# GlobalVars: ${formatCompactList(globalVars)} | LocalVars: ${formatCompactList(localVars)} | Lists: ${formatCompactList(allLists)}\n")
        headerBuilder.append("# Looks: ${formatCompactList(looks)} | Sounds: ${formatCompactList(sounds)} | Files: ${formatCompactList(projectFiles)}\n")
        headerBuilder.append(buildScriptHeader(activeScript))

        val state = TraversalState(targetBrick)
        val realBricks = activeScript.brickList.filter {
            !it.isPhantom && !it.javaClass.simpleName.startsWith("Kove")
        }

        serializeBricksHierarchy(
            realBricks,
            prefixBodyBuilder,
            suffixBodyBuilder,
            state,
            indent = 4
        )

        val rawPrefixLines = prefixBodyBuilder.toString().lines().filter { it.isNotEmpty() }
        val windowedPrefixLines = trimPrefixLines(rawPrefixLines)

        val rawSuffixLines = suffixBodyBuilder.toString().lines().filter { it.isNotEmpty() }
        val windowedSuffixLines = rawSuffixLines.take(MAX_SUFFIX_BODY_LINES)

        val prefix = if (windowedPrefixLines.isEmpty()) {
            headerBuilder.toString()
        } else {
            headerBuilder.toString() + windowedPrefixLines.joinToString("\n") + "\n"
        }

        val suffix = if (windowedSuffixLines.isEmpty()) {
            "\n"
        } else {
            "\n" + windowedSuffixLines.joinToString("\n") + "\n"
        }

        return Pair(prefix, suffix)
    }

    private fun compactStringLiteral(raw: String, maxLen: Int = MAX_STRING_LITERAL_LEN): String {
        val singleLine = raw.replace("\r", "").replace("\n", " ").replace(Regex("\\s+"), " ").trim()
        val cut = if (singleLine.length > maxLen) {
            singleLine.take(maxLen).trimEnd() + "..."
        } else {
            singleLine
        }
        return escapeStr(cut)
    }

    private fun trimPrefixLines(lines: List<String>): List<String> {
        if (lines.size <= MAX_PREFIX_BODY_LINES) return lines
        val cutIndex = lines.size - MAX_PREFIX_BODY_LINES
        val tail = lines.subList(cutIndex, lines.size)

        val rescuedParents = mutableListOf<String>()
        var neededIndent = tail.firstOrNull()?.indexOfFirst { it != ' ' }?.let { if (it < 0) 4 else it } ?: 4
        var idx = cutIndex - 1
        while (idx >= 0 && neededIndent > 4) {
            val line = lines[idx]
            val lineIndent = line.indexOfFirst { it != ' ' }.let { if (it < 0) 0 else it }
            if (lineIndent < neededIndent && line.trimEnd().endsWith(":")) {
                rescuedParents.add(0, line)
                neededIndent = lineIndent
            }
            idx--
        }
        return rescuedParents + tail
    }

    private fun formatCompactList(items: List<String>): String {
        return items.joinToString(", ", "[", "]")
    }

    private fun buildScriptHeader(script: Script): String {
        val scriptType = script.javaClass.simpleName
        val decoratorArg = getScriptDecoratorArg(script)
        val funcName = toSnakeCase(scriptType.removeSuffix("Script")).ifEmpty { "on_event" }
        val decorator = if (decoratorArg.isNotEmpty()) "@$scriptType($decoratorArg)\n" else "@$scriptType\n"
        return "${decorator}def $funcName():\n"
    }

    private fun getScriptDecoratorArg(script: Script): String {
        return try {
            when (script.javaClass.simpleName) {
                "BroadcastScript" -> {
                    val field = script.javaClass.getDeclaredField("receivedMessage")
                    field.isAccessible = true
                    val msg = field.get(script) as? String
                    if (!msg.isNullOrEmpty()) "\"${escapeStr(msg)}\"" else ""
                }
                "WhenConditionScript" -> {
                    val field = script.javaClass.getDeclaredField("formula")
                    field.isAccessible = true
                    val formula = field.get(script) as? Formula
                    if (formula != null) serializeFormula(formula.formulaTree) else ""
                }
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun serializeBricksHierarchy(
        bricks: List<Brick>,
        prefixBuilder: StringBuilder,
        suffixBuilder: StringBuilder,
        state: TraversalState,
        indent: Int
    ) {
        val spaces = " ".repeat(indent)

        for (brick in bricks) {
            if (brick.isCommentedOut || brick.isPhantom) continue
            val brickType = brick.javaClass.simpleName
            if (brickType.startsWith("Kove")) continue

            fun currentBuilder() = if (!state.isPastCursor) prefixBuilder else suffixBuilder

            if (brickType == "NoteBrick") {
                val noteFormula = getFormulaFromBrick(brick, Brick.BrickField.NOTE)
                val rawNote = noteFormula?.formulaTree?.value
                    ?: noteFormula?.let { serializeFormula(it.formulaTree).trim('"', '\'') }
                    ?: ""
                val cleanNote = rawNote.trim('"', '\'').trim()
                if (cleanNote.isNotEmpty()) {
                    for (noteLine in cleanNote.lines()) {
                        val t = noteLine.trim()
                        if (t.isNotEmpty()) {
                            currentBuilder().append(spaces).append("# $t\n")
                        }
                    }
                }
                if (brick == state.targetBrick) state.isPastCursor = true
                continue
            }

            if (brickType.startsWith("IfLogicBegin") || brickType.startsWith("IfThenLogicBegin")) {
                val condFormula = getFormulaFromBrick(brick, Brick.BrickField.IF_CONDITION)
                val condStr = condFormula?.let { serializeFormula(it.formulaTree) } ?: "True"
                currentBuilder().append(spaces).append("if $condStr:\n")
                if (brick == state.targetBrick) state.isPastCursor = true

                if (brick is CompositeBrick) {
                    serializeBricksHierarchy(brick.nestedBricks, prefixBuilder, suffixBuilder, state, indent + 4)

                    if (brick is IfLogicBeginBrick) {
                        for (branch in brick.elseIfBranches) {
                            val elifCond = serializeFormula(branch.condition.formulaTree)
                            currentBuilder().append(spaces).append("elif $elifCond:\n")
                            serializeBricksHierarchy(branch.branchBricks, prefixBuilder, suffixBuilder, state, indent + 4)
                        }
                        if (brick.hasSecondaryList() && !brick.secondaryNestedBricks.isNullOrEmpty()) {
                            currentBuilder().append(spaces).append("else:\n")
                            serializeBricksHierarchy(brick.secondaryNestedBricks, prefixBuilder, suffixBuilder, state, indent + 4)
                        }
                    }
                }
                continue
            }

            if (brick is TryCatchFinallyBrick) {
                currentBuilder().append(spaces).append("try:\n")
                if (brick == state.targetBrick) state.isPastCursor = true
                serializeBricksHierarchy(brick.nestedBricks, prefixBuilder, suffixBuilder, state, indent + 4)

                val catchPart = brick.allParts.firstOrNull { it is TryCatchFinallyBrick.CatchBrick } as? TryCatchFinallyBrick.CatchBrick
                val errVar = catchPart?.userVariable?.name ?: "err"
                currentBuilder().append(spaces).append("except(var=\"${escapeStr(errVar)}\"):\n")
                serializeBricksHierarchy(brick.secondaryNestedBricks, prefixBuilder, suffixBuilder, state, indent + 4)

                if (!brick.thirdNestedBricks.isNullOrEmpty()) {
                    currentBuilder().append(spaces).append("finally:\n")
                    serializeBricksHierarchy(brick.thirdNestedBricks, prefixBuilder, suffixBuilder, state, indent + 4)
                }
                continue
            }

            if (brickType == "SetVariableBrick" || brickType == "ChangeVariableBrick") {
                val dslName = if (brickType == "SetVariableBrick") "set_var" else "change_var"
                val varName = extractUserVariableName(brick).ifEmpty { "var" }
                val valFormula = getAllFormulasFromBrick(brick).values.firstOrNull()?.let { serializeFormula(it.formulaTree) } ?: "0"
                currentBuilder().append(spaces).append("$dslName(var=\"${escapeStr(varName)}\", val=$valFormula)\n")
                if (brick == state.targetBrick) state.isPastCursor = true
                continue
            }

            val spec = KoveDslRegistry.getByClassName(brickType)
            val dslName = spec?.dslName ?: toSnakeCase(brickType.removeSuffix("Brick"))

            if (brick is CompositeBrick) {
                val headerCall = when (brickType) {
                    "ForeverBrick" -> "forever():"
                    "InstantBrick" -> "instant():"
                    "RepeatBrick" -> {
                        val times = getFormulaFromBrick(brick, Brick.BrickField.TIMES_TO_REPEAT)?.let { serializeFormula(it.formulaTree) } ?: "1"
                        "repeat($times):"
                    }
                    "RepeatUntilBrick" -> {
                        val cond = getFormulaFromBrick(brick, Brick.BrickField.REPEAT_UNTIL_CONDITION)?.let { serializeFormula(it.formulaTree) } ?: "False"
                        "repeat_until($cond):"
                    }
                    "ForVariableFromToBrick" -> {
                        val varName = extractUserVariableName(brick)
                        val from = getFormulaFromBrick(brick, Brick.BrickField.FOR_LOOP_FROM)?.let { serializeFormula(it.formulaTree) } ?: "1"
                        val to = getFormulaFromBrick(brick, Brick.BrickField.FOR_LOOP_TO)?.let { serializeFormula(it.formulaTree) } ?: "10"
                        "for_variable(var=\"${escapeStr(varName)}\", from_val=$from, to_val=$to):"
                    }
                    "ForItemInUserListBrick" -> {
                        val varName = extractUserVariableName(brick)
                        val listName = extractUserListName(brick)
                        "for_item(var=\"${escapeStr(varName)}\", list=\"${escapeStr(listName)}\"):"
                    }
                    else -> {
                        val args = collectBrickArgs(brick, spec)
                        formatCall(dslName, args) + ":"
                    }
                }
                currentBuilder().append(spaces).append("$headerCall\n")
                if (brick == state.targetBrick) state.isPastCursor = true
                serializeBricksHierarchy(brick.nestedBricks, prefixBuilder, suffixBuilder, state, indent + 4)
                continue
            }

            val args = collectBrickArgs(brick, spec)
            currentBuilder().append(spaces).append(formatCall(dslName, args)).append("\n")
            if (brick == state.targetBrick) state.isPastCursor = true
        }
    }

    private fun collectBrickArgs(brick: Brick, spec: DslBrickSpec?): List<Pair<String, String>> {
        val args = mutableListOf<Pair<String, String>>()
        val used = mutableSetOf<String>()

        val varName = extractUserVariableName(brick)
        if (varName.isNotEmpty()) {
            args.add("var" to "\"${escapeStr(varName)}\"")
            used.add("var")
        }
        val listName = extractUserListName(brick)
        if (listName.isNotEmpty()) {
            args.add("list" to "\"${escapeStr(listName)}\"")
            used.add("list")
        }

        val formulas = getAllFormulasFromBrick(brick)
        for ((bf, formula) in formulas) {
            val pname = spec?.fieldToParam?.get(bf.name) ?: toSnakeCase(bf.name)
            if (used.add(pname)) {
                args.add(pname to serializeFormula(formula.formulaTree))
            }
        }

        val primitives = getPrimitiveFields(brick)
        for ((fieldName, rawValue) in primitives) {
            val ddSlug = KoveDslRegistry.dropdownIndexToSlug(spec, fieldName, rawValue)
            val pname = spec?.primitiveByField?.get(fieldName)?.paramName ?: toSnakeCase(fieldName)
            if (!used.add(pname)) continue

            val valStr = if (ddSlug != null) {
                "\"$ddSlug\""
            } else {
                when (rawValue) {
                    is String -> "\"${compactStringLiteral(rawValue)}\""
                    is Boolean -> if (rawValue) "True" else "False"
                    is Enum<*> -> "\"${rawValue.name.lowercase()}\""
                    else -> rawValue.toString()
                }
            }
            args.add(pname to valStr)
        }

        return args
    }

    private fun formatCall(dslName: String, args: List<Pair<String, String>>): String {
        return when (args.size) {
            0 -> "$dslName()"
            1 -> "$dslName(${args[0].second})"
            else -> "$dslName(${args.joinToString(", ") { "${it.first}=${it.second}" }})"
        }
    }

    fun serializeFormula(element: FormulaElement?): String {
        if (element == null) return ""
        return when (element.elementType) {
            FormulaElement.ElementType.NUMBER -> element.value ?: "0"
            FormulaElement.ElementType.STRING -> "\"${compactStringLiteral(element.value ?: "")}\""
            FormulaElement.ElementType.USER_VARIABLE -> "var(\"${escapeStr(element.value ?: "")}\")"
            FormulaElement.ElementType.USER_LIST -> "list(\"${escapeStr(element.value ?: "")}\")"
            FormulaElement.ElementType.SENSOR -> "sensor(\"${escapeStr(element.value ?: "")}\")"
            FormulaElement.ElementType.COLLISION_FORMULA -> "touches(\"${escapeStr(element.value ?: "")}\")"
            FormulaElement.ElementType.USER_DEFINED_BRICK_INPUT -> "input(\"${escapeStr(element.value ?: "")}\")"
            FormulaElement.ElementType.OPERATOR -> {
                val op = mapOperatorToSymbol(element.value)
                val left = serializeFormula(element.leftChild)
                val right = serializeFormula(element.rightChild)
                when {
                    left.isNotEmpty() && right.isNotEmpty() -> "($left $op $right)"
                    right.isNotEmpty() -> if (op == "not") "(not $right)" else "($op$right)"
                    left.isNotEmpty() -> left
                    else -> "0"
                }
            }
            FormulaElement.ElementType.FUNCTION -> {
                val funcName = element.value.lowercase()
                val args = mutableListOf<String>()
                if (element.leftChild != null) args.add(serializeFormula(element.leftChild))
                if (element.rightChild != null) args.add(serializeFormula(element.rightChild))
                element.additionalChildren?.forEach { args.add(serializeFormula(it)) }
                "$funcName(${args.joinToString(", ")})"
            }
            else -> element.value ?: ""
        }
    }

    private fun getFormulaFromBrick(brick: Brick, field: Brick.BrickField): Formula? {
        return if (brick is FormulaBrick) brick.allFormulaFieldsWithFormulas?.get(field) else null
    }

    private fun getAllFormulasFromBrick(brick: Brick): Map<Brick.BrickField, Formula> {
        val result = linkedMapOf<Brick.BrickField, Formula>()
        if (brick is FormulaBrick) {
            brick.allFormulaFieldsWithFormulas?.let { result.putAll(it) }
        }
        return result
    }

    private fun extractUserVariableName(brick: Brick): String {
        var clazz: Class<*>? = brick.javaClass
        while (clazz != null && clazz.name.startsWith("org.catrobat.catroid")) {
            for (field in clazz.declaredFields) {
                if (UserVariable::class.java.isAssignableFrom(field.type)) {
                    field.isAccessible = true
                    val uVar = field.get(brick) as? UserVariable
                    if (!uVar?.name.isNullOrEmpty()) return uVar!!.name
                }
            }
            clazz = clazz.superclass
        }
        return ""
    }

    private fun extractUserListName(brick: Brick): String {
        var clazz: Class<*>? = brick.javaClass
        while (clazz != null && clazz.name.startsWith("org.catrobat.catroid")) {
            for (field in clazz.declaredFields) {
                if (UserList::class.java.isAssignableFrom(field.type)) {
                    field.isAccessible = true
                    val uList = field.get(brick) as? UserList
                    if (!uList?.name.isNullOrEmpty()) return uList!!.name
                }
            }
            clazz = clazz.superclass
        }
        return ""
    }

    private fun getPrimitiveFields(brick: Brick): Map<String, Any> {
        val result = linkedMapOf<String, Any>()
        var clazz: Class<*>? = brick.javaClass
        while (clazz != null && clazz.name.startsWith("org.catrobat.catroid")) {
            for (field in clazz.declaredFields) {
                if (Modifier.isTransient(field.modifiers) || Modifier.isStatic(field.modifiers)) continue
                if (ignoredPrimitiveFields.contains(field.name)) continue

                val type = field.type
                if (type.isPrimitive || type == String::class.java || type.isEnum) {
                    field.isAccessible = true
                    val value = field.get(brick)
                    if (value != null && !result.containsKey(field.name)) {
                        result[field.name] = value
                    }
                } else if (LookData::class.java.isAssignableFrom(type) || SoundInfo::class.java.isAssignableFrom(type)) {
                    field.isAccessible = true
                    val value = field.get(brick)
                    if (value != null && !result.containsKey(field.name)) {
                        try {
                            val name = value.javaClass.getMethod("getName").invoke(value) as? String
                            if (name != null) result[field.name] = name
                        } catch (_: Exception) {}
                    }
                }
            }
            clazz = clazz.superclass
        }
        return result
    }

    private fun escapeStr(s: String): String {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "")
    }

    private fun mapOperatorToSymbol(op: String): String {
        return when (op) {
            "PLUS" -> "+"
            "MINUS" -> "-"
            "MULT" -> "*"
            "DIVIDE" -> "/"
            "POW" -> "**"
            "MOD" -> "%"
            "EQUAL" -> "=="
            "NOT_EQUAL" -> "!="
            "GREATER_THAN" -> ">"
            "GREATER_OR_EQUAL" -> ">="
            "SMALLER_THAN" -> "<"
            "SMALLER_OR_EQUAL" -> "<="
            "LOGICAL_AND" -> "and"
            "LOGICAL_OR" -> "or"
            "LOGICAL_NOT" -> "not"
            "CONCAT" -> ".."
            else -> op
        }
    }

    private fun toSnakeCase(s: String): String {
        return s.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()
    }
}