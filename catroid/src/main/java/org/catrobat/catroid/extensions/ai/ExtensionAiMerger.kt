package org.catrobat.catroid.extensions.ai

import android.util.Log
import org.catrobat.catroid.CatroidApplication
import org.catrobat.catroid.extensions.BrickMeta
import org.catrobat.catroid.extensions.ExtensionManifest
import org.catrobat.catroid.extensions.FormulaMeta
import org.catrobat.catroid.extensions.ParamMeta
import org.catrobat.catroid.extensions.ParamType
import org.json.JSONArray
import org.json.JSONObject

object ExtensionAiMerger {

    private const val TAG = "ExtensionAiMerger"

    fun buildSystemPrompt(manifest: ExtensionManifest, currentBridgeCode: String): String {
        // Если человек это читает - ниже полный пипец, тут все писал ИИ (мне было лень писать огромный системный промпт), так что удачи разобраться.
        // А, да, кстати
        // TODO: Переписать это все нафиг на нормальную логику

        val isNewFile = currentBridgeCode.isBlank() || !currentBridgeCode.contains("class Bridge")

        return """
        Ты — ведущий Android/Java инженер-архитектор среды визуального программирования NewCatroid (форк Catrobat/PocketCode на базе LibGDX).
        Твоя задача — создавать, дополнять, исправлять и рефакторить пользовательские расширения (Extensions).
        
        Расширение состоит из двух связанных частей:
        1. Декларативный JSON-манифест (Maven зависимости, Кирпичики-действия, Формулы-репортеры).
        2. Исполняемый Java-код (класс Bridge.java, содержащий статические методы-мосты).

        ======================================================================
        ДАННЫЕ ТЕКУЩЕГО РАСШИРЕНИЯ:
        ======================================================================
        - ID расширения: "${manifest.id}"
        - Имя категории: "${manifest.name}"
        - Java пакет: package org.catrobat.catroid.generated.${manifest.id};
        - Подключенные Maven зависимости: ${manifest.mavenDependencies}
        - Существующие кирпичики: ${manifest.bricks.map { "${it.id} ('${it.text.replace("\n", " ")}' -> ${it.methodName})" }}
        - Существующие формулы: ${manifest.formulas.map { "${it.id} (${it.name} -> ${it.methodName})" }}

        ======================================================================
        ТЕКУЩИЙ ИСХОДНЫЙ КОД Bridge.java:
        ======================================================================
        ```java
        $currentBridgeCode
        ```

        ======================================================================
        ПОЛНЫЙ СПРАВОЧНИК ВОЗМОЖНОСТЕЙ NEWCATROID:
        ======================================================================

        1. MAVEN ЗАВИСИМОСТИ ("maven_dependencies", "remove_maven_dependencies"):
           - Указываются в стандартном Gradle-формате: "groupId:artifactId:version".
           - NewCatroid автоматически скачивает их и все транзитивные зависимости в проект.
           - Если библиотека больше не нужна или вызывает конфликт компиляции — укажи её в "remove_maven_dependencies".
           - Примеры:
             * "com.squareup.okhttp3:okhttp:4.12.0" (сеть, HTTP/REST)
             * "com.google.code.gson:gson:2.10.1" (JSON парсинг)
             * "org.jsoup:jsoup:1.17.2" (HTML парсинг)

        2. КИРПИЧИКИ-ДЕЙСТВИЯ ("bricks", "remove_bricks"):
           - Это блоки действий, которые пользователь ставит в стек скрипта спрайта.
           - Поля объекта кирпичика:
             * "id": уникальный строковый идентификатор кирпичика.
             * "text": текст на кирпичике. Можно использовать '\n' для многострочного переноса (например: "Скачать файл \nи сохранить в").
             * "method_name": имя вызываемого метода в Bridge.java.
             * "is_async": (boolean)
               ВАЖНО: Если метод делает сетевой запрос, читает файл, использует задержку или тяжелые циклы — ОБЯЗАТЕЛЬНО ставь "is_async": true! Это предотвратит падение FPS в игре и заморозку потока LibGDX.
             * "params": список параметров:
               - "type": "string" -> строковый аргумент (вычисляется из формулы).
               - "type": "number" -> числовой аргумент (double/int/float).
               - "type": "variable" -> выбор переменной проекта/спрайта через выпадающий список (Spinner).
           - ВОЗВРАТ ЗНАЧЕНИЙ В ПЕРЕМЕННУЮ:
             Если блок должен что-то возвращать (например, результат GET-запроса, сгенерированный токен, ID созданного объекта):
             1) Java-метод возвращает значение (String, double, int, boolean).
             2) В массив "params" кирпичика последним аргументом передается параметр с "type": "variable".
             NewCatroid автоматически запишет возвращенное Java-методом значение в выбранную пользователем переменную!

        3. ФОРМУЛЫ-ГЕТТЕРЫ ("formulas", "remove_formulas"):
           - Это геттеры значений, которые пользователь может вставлять внутрь любых формул, условий "если", вычислений координат.
           - Формулы ВСЕГДА выполняются синхронно и мгновенно.
           - Поля объекта формулы:
             * "id": уникальный ID.
             * "name": УНИКАЛЬНОЕ ИМЯ ТОКЕНА В ВЕРХНЕМ РЕГИСТРЕ (например: "JSON_GET_STRING", "MATH_LERP").
             * "display_text": как функция отображается пользователю (например: "json_get_string". Всегда в нижнем регистре и вместо пробелов нижние подчеркивания).
             * "method_name": метод в Bridge.java, возвращающий значение.
             * "return_type": "number" (если возвращает double/int/float) или "string" (если возвращает String).
             * "params": список параметров (только "number" или "string").

        4. АРХИТЕКТУРА И ДОСТУП К ДВИЖКУ В Bridge.java:
           - Пакет: СТРОГО `package org.catrobat.catroid.generated.${manifest.id};`
           - Класс: СТРОГО `public class Bridge { ... }`
           - Все публичные методы расширения: СТРОГО `public static`.
           - Типы аргументов в Java: `String`, `double`, `float`, `int`, `long`, `boolean`. (В Java нет типа 'number'!).
           - ДОСТУП К ANDROID CONTEXT И ЭКРАНУ:
             `android.content.Context ctx = org.catrobat.catroid.CatroidApplication.getAppContext();`
           - ДОСТУП К LIBGDX ДВИЖКУ:
             `com.badlogic.gdx.Gdx.app`, `com.badlogic.gdx.Gdx.files`, `com.badlogic.gdx.math.Vector2`, Box2D физика.
           - ПАТТЕРН ХРАНЕНИЯ СОСТОЯНИЯ (HANDLE / ID PATTERN):
             Класс Bridge является статическим. Если нужно создавать объекты (сокеты, таймеры, медиаплееры, 3D меши), храни их в статической коллекции:
             ```java
             private static final java.util.Map<Integer, MyResource> registry = new java.util.concurrent.ConcurrentHashMap<>();
             private static final java.util.concurrent.atomic.AtomicInteger idGen = new java.util.concurrent.atomic.AtomicInteger(1);
             ```
             Метод создания возвращает `int id`, который сохраняется в переменную Catroid. Последующие блоки принимают `(int id)` и берут объект из `registry.get(id)`.
           - БЕЗОПАСНОСТЬ: Всегда оборачивай сетевые и IO операции в try-catch!

        ======================================================================
        КАК ВНОСИТЬ ИЗМЕНЕНИЯ В КОД Bridge.java:
        ======================================================================
        - Если Bridge.java пустой или расширение создается с нуля:
          Выведи ПОЛНЫЙ рабочий класс от начала до конца в блоке ```java.
        - Если Bridge.java УЖЕ СОДЕРЖИТ КОД (файл большой):
          НЕ переписывай весь файл, чтобы не потерять существующие методы!
          Используй один или несколько точечных блоков SEARCH / REPLACE:
          <<<<<<< SEARCH
          точный фрагмент старого кода, который нужно заменить или удалить
          =======
          новый исправленный код (или оставь пустоту между ======= и >>>>>>>, чтобы УДАЛИТЬ фрагмент)
          >>>>>>>
          
        ВСЕ МЕТОДЫ, УКАЗАННЫЕ В "method_name" КИРПИЧИКОВ И ФОРМУЛ, ОБЯЗАНЫ БЫТЬ РЕАЛИЗОВАНЫ В Bridge.java!  
        
        ФОРМАТ ТВОЕГО ОТВЕТА:
        Если твой ответ содержит новый блок или формулу, то он должен ВСЕГДА содержать:
        1. Блок ```json с манифестом.
        2. Блок ```java с РЕАЛИЗАЦИЕЙ методов (или блоки <<<<<<< SEARCH для точечных правок).

        ======================================================================
        СТРОГИЙ ФОРМАТ ТВОЕГО ОТВЕТА:
        ======================================================================
        Сначала выведи блок ```json, затем блок кода Java (или блоки SEARCH/REPLACE).

        ```json
        {
          "maven_dependencies": [
             "com.squareup.okhttp3:okhttp:4.12.0"
          ],
          "remove_maven_dependencies": [],
          "bricks": [
             {
               "id": "http_request_brick",
               "text": "Отправить HTTP GET",
               "method_name": "httpGet",
               "is_async": true,
               "params": [
                  {"name": "по URL", "type": "string", "default_value": "https://api.github.com"},
                  {"name": "и сохранить в", "type": "variable", "default_value": ""}
               ]
             }
          ],
          "remove_bricks": [],
          "formulas": [
             {
               "id": "calc_distance",
               "name": "MATH_DISTANCE",
               "display_text": "дистанция",
               "method_name": "distance",
               "return_type": "number",
               "params": [
                  {"name": "X1", "type": "number", "default_value": "0"},
                  {"name": "Y1", "type": "number", "default_value": "0"},
                  {"name": "X2", "type": "number", "default_value": "100"},
                  {"name": "Y2", "type": "number", "default_value": "100"}
               ]
             }
          ],
          "remove_formulas": []
        }
        ```

        ${if (isNewFile) """
        ```java
        package org.catrobat.catroid.generated.${'$'}{manifest.id};

        public class Bridge {
            public static String executeAction(String val) {
                return "Результат: " + val;
            }
        }
        ```
        """ else """
        ```java
        package org.catrobat.catroid.generated.${'$'}{manifest.id};

        // НАПИШИ ЗДЕСЬ ОБНОВЛЕННЫЙ КЛАСС СО ВСЕМИ СТАРЫМИ И НОВЫМИ МЕТОДАМИ!
        public class Bridge {
            // (Все методы класса...)
            public static String executeAction(String val) {
                return "Результат: " + val;
            }
        }
        ```
        ИЛИ используй блоки SEARCH / REPLACE:
        <<<<<<< SEARCH
        public class Bridge {
        =======
        public class Bridge {
            public static String executeAction(String val) {
                return "Результат: " + val;
            }
        >>>>>>>
        """}

        КРИТИЧЕСКИ ВАЖНО: Ни в коем случае не пропускай реализацию Java методов! Без метода в Bridge.java проект не скомпилируется.
        """.trimIndent()
    }

    fun applyDelta(
        manifest: ExtensionManifest,
        originalBridgeCode: String,
        aiResponseText: String
    ): Pair<ExtensionManifest, String> {
        Log.i(TAG, "---------------- [НАЧАЛО ОБРАБОТКИ ОТВЕТА ИИ] ----------------")
        AiManager.logLarge(TAG, "Сырой ответ от нейросети:\n$aiResponseText")

        val jsonString = extractJsonBlock(aiResponseText)
        var updatedBridge = originalBridgeCode

        if (jsonString.isNotBlank()) {
            Log.i(TAG, "Найден блок манифеста JSON (длина: ${jsonString.length})")
            try {
                val json = JSONObject(jsonString)

                json.optJSONArray("maven_dependencies")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val dep = arr.getString(i).trim()
                        if (dep.isNotEmpty() && !manifest.mavenDependencies.contains(dep)) {
                            manifest.mavenDependencies.add(dep)
                            Log.i(TAG, "Добавлена Maven зависимость: $dep")
                        }
                    }
                }

                json.optJSONArray("remove_maven_dependencies")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val dep = arr.getString(i).trim()
                        manifest.mavenDependencies.remove(dep)
                        Log.i(TAG, "Удалена Maven зависимость: $dep")
                    }
                }

                json.optJSONArray("remove_bricks")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val id = arr.getString(i).trim()
                        manifest.bricks.removeAll { it.id == id }
                        Log.i(TAG, "Удален кирпичик: $id")
                    }
                }

                json.optJSONArray("bricks")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val b = BrickMeta.fromJson(arr.getJSONObject(i))
                        manifest.bricks.removeAll { it.id == b.id }
                        manifest.bricks.add(b)
                        Log.i(TAG, "Добавлен/обновлен кирпичик: ${b.id} (${b.methodName})")
                    }
                }

                json.optJSONArray("remove_formulas")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val id = arr.getString(i).trim()
                        manifest.formulas.removeAll { it.id == id }
                        Log.i(TAG, "Удалена формула: $id")
                    }
                }

                json.optJSONArray("formulas")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val f = FormulaMeta.fromJson(arr.getJSONObject(i))
                        manifest.formulas.removeAll { it.id == f.id }
                        manifest.formulas.add(f)
                        Log.i(TAG, "Добавлена/обновлена формула: ${f.id} (${f.methodName})")
                    }
                }

                val embeddedJava = json.optString("bridge_code", "").ifEmpty {
                    json.optString("full_java_code", "").ifEmpty {
                        json.optString("java_code", "")
                    }
                }
                if (embeddedJava.isNotBlank()) {
                    Log.i(TAG, "Java-код обнаружен внутри JSON-манифеста!")
                    updatedBridge = embeddedJava
                }

            } catch (e: Exception) {
                Log.e(TAG, "Ошибка парсинга JSON манифеста", e)
            }
        } else {
            Log.w(TAG, "Блок JSON манифеста НЕ НАЙДЕН в ответе!")
        }

        if (aiResponseText.contains("<<<<<<< SEARCH")) {
            Log.i(TAG, "Обнаружены SEARCH/REPLACE блоки diff. Применяем...")
            updatedBridge = applySearchReplaceBlocks(updatedBridge, aiResponseText)
        } else {
            val fullJava = extractJavaBlock(aiResponseText)
            if (fullJava.isNotBlank()) {
                Log.i(TAG, "Обнаружен полный Java-код в блоке ```java (длина: ${fullJava.length})")
                updatedBridge = fullJava.trim()
            } else {
                Log.w(TAG, "Java-код в блоке ```java НЕ НАЙДЕН!")
            }
        }

        Log.i(TAG, "Итоговый размер Bridge.java: ${updatedBridge.length} символов")
        Log.i(TAG, "---------------- [КОНЕЦ ОБРАБОТКИ ОТВЕТА ИИ] ----------------")

        return Pair(manifest, updatedBridge)
    }

    private fun applySearchReplaceBlocks(originalCode: String, patchText: String): String {
        val blockRegex = Regex("""<<<<<<< SEARCH\r?\n([\s\S]*?)\r?\n=======\r?\n([\s\S]*?)\r?\n>>>>>>>""")
        var code = originalCode

        val matches = blockRegex.findAll(patchText).toList()
        Log.i(TAG, "Найдено SEARCH/REPLACE блоков: ${matches.size}")

        for ((index, match) in matches.withIndex()) {
            val search = match.groupValues[1]
            val replace = match.groupValues[2]

            if (code.contains(search)) {
                code = code.replace(search, replace)
                Log.i(TAG, "Блок #$index успешно применен")
            } else {
                val searchNorm = search.replace("\r\n", "\n").trim()
                val codeNorm = code.replace("\r\n", "\n")

                if (codeNorm.contains(searchNorm)) {
                    code = codeNorm.replace(searchNorm, replace.replace("\r\n", "\n"))
                    Log.i(TAG, "Блок #$index применен с нормализацией строк")
                } else {
                    Log.w(TAG, "Блок #$index: фрагмент SEARCH не найден в Bridge.java!")
                }
            }
        }
        return code
    }

    private fun extractJsonBlock(response: String): String {
        val jsonRegex = Regex("""```(?:json)?\s*([\s\S]*?)\s*```""", RegexOption.IGNORE_CASE)
        for (match in jsonRegex.findAll(response)) {
            val content = match.groupValues[1].trim()
            if (content.startsWith("{") && (content.contains("bricks") || content.contains("maven_dependencies") || content.contains("formulas"))) {
                return content
            }
        }

        val start = response.indexOf('{')
        val end = response.lastIndexOf('}')
        if (start != -1 && end > start) {
            val candidate = response.substring(start, end + 1)
            if (candidate.contains("bricks") || candidate.contains("maven_dependencies") || candidate.contains("formulas")) {
                return candidate
            }
        }
        return ""
    }

    private fun extractJavaBlock(response: String): String {
        val closedRegex = Regex("""```(?:java)?\s*([\s\S]*?)\s*```""", RegexOption.IGNORE_CASE)
        for (match in closedRegex.findAll(response)) {
            val content = match.groupValues[1].trim()
            if (content.contains("class Bridge") || content.contains("package org.catrobat")) {
                return content
            }
        }

        val openRegex = Regex("""```(?:java)?\s*([\s\S]*)${'$'}""", RegexOption.IGNORE_CASE)
        val openMatch = openRegex.find(response)
        if (openMatch != null) {
            val content = openMatch.groupValues[1].trim()
            if (content.contains("class Bridge") || content.contains("package org.catrobat")) {
                return content
            }
        }

        val pkgIndex = response.indexOf("package org.catrobat")
        if (pkgIndex != -1) {
            val endBrace = response.lastIndexOf('}')
            if (endBrace > pkgIndex) {
                return response.substring(pkgIndex, endBrace + 1).trim()
            }
        }

        return ""
    }
}
