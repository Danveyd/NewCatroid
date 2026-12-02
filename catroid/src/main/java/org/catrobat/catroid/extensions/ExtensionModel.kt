package org.catrobat.catroid.extensions

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.Serializable

enum class ParamType {
    STRING, NUMBER, VARIABLE
}

data class ParamMeta(
    val name: String,
    val type: ParamType,
    val defaultValue: String
) : Serializable {
    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("type", type.name.lowercase())
        put("default_value", defaultValue)
    }

    companion object {
        fun fromJson(json: JSONObject): ParamMeta = ParamMeta(
            name = json.optString("name", "param"),
            type = when (json.optString("type", "string").lowercase()) {
                "number" -> ParamType.NUMBER
                "variable" -> ParamType.VARIABLE
                else -> ParamType.STRING
            },
            defaultValue = json.optString("default_value", "")
        )
    }
}

data class BrickMeta(
    val id: String,
    val text: String,
    val methodName: String,
    val isAsync: Boolean = false,
    val params: List<ParamMeta>
) : Serializable {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("method_name", methodName)
        put("is_async", isAsync)
        val arr = JSONArray()
        params.forEach { arr.put(it.toJson()) }
        put("params", arr)
    }

    companion object {
        fun fromJson(json: JSONObject): BrickMeta {
            val paramsList = mutableListOf<ParamMeta>()
            val arr = json.optJSONArray("params")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    paramsList.add(ParamMeta.fromJson(arr.getJSONObject(i)))
                }
            }
            return BrickMeta(
                id = json.optString("id"),
                text = json.optString("text"),
                methodName = json.optString("method_name"),
                isAsync = json.optBoolean("is_async", false),
                params = paramsList
            )
        }
    }
}

data class FormulaMeta(
    val id: String,
    val name: String,
    val displayText: String,
    val methodName: String,
    val returnType: String,
    val params: List<ParamMeta>
) : Serializable {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("display_text", displayText)
        put("method_name", methodName)
        put("return_type", returnType)
        val arr = JSONArray()
        params.forEach { arr.put(it.toJson()) }
        put("params", arr)
    }

    companion object {
        fun fromJson(json: JSONObject): FormulaMeta {
            val paramsList = mutableListOf<ParamMeta>()
            val arr = json.optJSONArray("params")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    paramsList.add(ParamMeta.fromJson(arr.getJSONObject(i)))
                }
            }
            return FormulaMeta(
                id = json.optString("id"),
                name = json.optString("name"),
                displayText = json.optString("display_text"),
                methodName = json.optString("method_name"),
                returnType = json.optString("return_type", "string"),
                params = paramsList
            )
        }
    }
}

data class ExtensionManifest(
    val id: String,
    var name: String,
    var color: String,
    var icon: String = "icon.png",
    var recursiveDependencies: Boolean = true,
    val mavenDependencies: MutableList<String>,
    val bricks: MutableList<BrickMeta>,
    val formulas: MutableList<FormulaMeta>
) : Serializable {

    fun saveToFile(file: File) {
        val json = JSONObject().apply {
            put("id", id)
            put("name", name)
            put("color", color)
            put("icon", icon)
            put("recursive_dependencies", recursiveDependencies)

            val deps = JSONArray()
            mavenDependencies.forEach { deps.put(it) }
            put("maven_dependencies", deps)

            val bArr = JSONArray()
            bricks.forEach { bArr.put(it.toJson()) }
            put("bricks", bArr)

            val fArr = JSONArray()
            formulas.forEach { fArr.put(it.toJson()) }
            put("formulas", fArr)
        }
        file.parentFile?.mkdirs()
        file.writeText(json.toString(4))
    }

    companion object {
        fun loadFromFile(file: File): ExtensionManifest? {
            if (!file.exists()) return null
            return try {
                val json = JSONObject(file.readText())
                val deps = mutableListOf<String>()
                json.optJSONArray("maven_dependencies")?.let {
                    for (i in 0 until it.length()) deps.add(it.getString(i))
                }
                val bricks = mutableListOf<BrickMeta>()
                json.optJSONArray("bricks")?.let {
                    for (i in 0 until it.length()) bricks.add(BrickMeta.fromJson(it.getJSONObject(i)))
                }
                val formulas = mutableListOf<FormulaMeta>()
                json.optJSONArray("formulas")?.let {
                    for (i in 0 until it.length()) formulas.add(FormulaMeta.fromJson(it.getJSONObject(i)))
                }

                ExtensionManifest(
                    id = json.optString("id"),
                    name = json.optString("name", "Unknown Extension"),
                    color = json.optString("color", "#FF5722"),
                    icon = json.optString("icon", "icon.png"),
                    recursiveDependencies = json.optBoolean("recursive_dependencies", true),
                    mavenDependencies = deps,
                    bricks = bricks,
                    formulas = formulas
                )
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }
    }
}
