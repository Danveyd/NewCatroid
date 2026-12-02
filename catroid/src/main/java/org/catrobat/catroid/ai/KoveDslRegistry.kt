package org.catrobat.catroid.ai

import android.util.Log
import org.catrobat.catroid.CatroidApplication
import org.json.JSONObject

data class DslPrimitiveParam(
    val fieldName: String,
    val paramName: String,
    val type: String,
    val dropdownOptions: List<String> = emptyList()
)

data class DslBrickSpec(
    val className: String,
    val dslName: String,
    val isComposite: Boolean,
    val fieldToParam: Map<String, String>,      // BrickField name -> DSL param name (e.g. VALUE_1 -> object_id)
    val paramToField: Map<String, String>,      // DSL param name -> BrickField name (e.g. object_id -> VALUE_1)
    val primitiveByField: Map<String, DslPrimitiveParam>, // Java field -> spec
    val primitiveByParam: Map<String, DslPrimitiveParam>  // DSL param -> spec
)

object KoveDslRegistry {
    private const val TAG = "KoveDslRegistry"
    private const val ASSET_FILE = "kove_dsl_v2.json"

    @Volatile
    private var loaded = false

    private val byClass = HashMap<String, DslBrickSpec>()
    private val byDsl = HashMap<String, DslBrickSpec>()

    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            try {
                val ctx = CatroidApplication.getAppContext()
                val jsonText = ctx.assets.open(ASSET_FILE).bufferedReader().use { it.readText() }
                val root = JSONObject(jsonText)
                val bricksObj = root.getJSONObject("bricks")

                val keys = bricksObj.keys()
                while (keys.hasNext()) {
                    val className = keys.next()
                    val b = bricksObj.getJSONObject(className)
                    val dslName = b.getString("dsl")
                    val isComposite = b.optBoolean("composite", false)

                    val f2p = LinkedHashMap<String, String>()
                    val p2f = LinkedHashMap<String, String>()
                    val formulasArr = b.optJSONArray("formulas")
                    if (formulasArr != null) {
                        for (i in 0 until formulasArr.length()) {
                            val fp = formulasArr.getJSONObject(i)
                            val bf = fp.getString("field")
                            val pn = fp.getString("param")
                            f2p[bf] = pn
                            p2f[pn.lowercase()] = bf
                        }
                    }

                    val primByField = LinkedHashMap<String, DslPrimitiveParam>()
                    val primByParam = LinkedHashMap<String, DslPrimitiveParam>()
                    val primArr = b.optJSONArray("primitives")
                    if (primArr != null) {
                        for (i in 0 until primArr.length()) {
                            val pp = primArr.getJSONObject(i)
                            val fn = pp.getString("field")
                            val pn = pp.getString("param")
                            val tp = pp.optString("type", "String")
                            val ddList = mutableListOf<String>()
                            val ddArr = pp.optJSONArray("dropdown")
                            if (ddArr != null) {
                                for (j in 0 until ddArr.length()) {
                                    ddList.add(ddArr.getString(j))
                                }
                            }
                            val spec = DslPrimitiveParam(fn, pn, tp, ddList)
                            primByField[fn] = spec
                            primByParam[pn.lowercase()] = spec
                            primByParam[fn.lowercase()] = spec
                        }
                    }

                    val brickSpec = DslBrickSpec(
                        className = className,
                        dslName = dslName,
                        isComposite = isComposite,
                        fieldToParam = f2p,
                        paramToField = p2f,
                        primitiveByField = primByField,
                        primitiveByParam = primByParam
                    )
                    byClass[className] = brickSpec
                    if (!byDsl.containsKey(dslName)) {
                        byDsl[dslName] = brickSpec
                    }
                }

                loaded = true
                Log.i(TAG, "Loaded DSL v2 registry: ${byClass.size} brick classes")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load $ASSET_FILE from assets!", e)
            }
        }
    }

    fun getByClassName(className: String): DslBrickSpec? {
        ensureLoaded()
        return byClass[className]
    }

    fun getByDslName(dslName: String): DslBrickSpec? {
        ensureLoaded()
        return byDsl[dslName.lowercase()]
    }

    fun dropdownIndexToSlug(spec: DslBrickSpec?, fieldName: String, rawValue: Any): String? {
        val prim = spec?.primitiveByField?.get(fieldName) ?: return null
        if (prim.dropdownOptions.isEmpty()) return null
        val idx = when (rawValue) {
            is Number -> rawValue.toInt()
            is Enum<*> -> rawValue.ordinal
            else -> rawValue.toString().toIntOrNull()
        } ?: return null
        return prim.dropdownOptions.getOrNull(idx)
    }

    fun dropdownSlugToIndex(spec: DslBrickSpec?, paramOrField: String, rawStr: String): Int? {
        val prim = spec?.primitiveByParam?.get(paramOrField.lowercase()) ?: return null
        if (prim.dropdownOptions.isEmpty()) return null
        val clean = rawStr.trim('"', '\'').lowercase()
        clean.toIntOrNull()?.let { if (it in prim.dropdownOptions.indices) return it }
        val exact = prim.dropdownOptions.indexOfFirst { it.equals(clean, ignoreCase = true) }
        if (exact != -1) return exact
        val partial = prim.dropdownOptions.indexOfFirst { it.contains(clean) || clean.contains(it) }
        return if (partial != -1) partial else null
    }
}