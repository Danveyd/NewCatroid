package org.catrobat.catroid.ui.settingsfragments

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.preference.EditTextPreference
import android.preference.ListPreference
import android.preference.Preference
import android.preference.PreferenceFragment
import android.preference.PreferenceManager
import org.catrobat.catroid.R
import org.catrobat.catroid.extensions.ai.AiManager
import org.catrobat.catroid.extensions.ai.AiProviderType
import org.catrobat.catroid.ui.AiScriptEditorActivity

class LlmSettingsFragment : PreferenceFragment() {

    companion object {
        const val TAG = "LlmSettingsFragment"
    }

    private lateinit var providerPref: ListPreference
    private lateinit var baseUrlPref: EditTextPreference
    private lateinit var modelPref: EditTextPreference
    private lateinit var apiKeyPref: EditTextPreference
    private lateinit var helpPref: Preference
    private lateinit var openEditorPref: Preference

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addPreferencesFromResource(R.xml.preference_llm)

        providerPref = findPreference(AiManager.PREF_AI_PROVIDER) as ListPreference
        baseUrlPref = findPreference(AiManager.PREF_AI_BASE_URL) as EditTextPreference
        modelPref = findPreference(AiManager.PREF_AI_MODEL) as EditTextPreference
        apiKeyPref = findPreference(AiManager.PREF_AI_API_KEY) as EditTextPreference
        helpPref = findPreference("pref_ai_help_link")
        openEditorPref = findPreference("pref_ai_open_script_editor")

        setupProviderList()
        updateViewsVisibility()

        providerPref.setOnPreferenceChangeListener { _, newValue ->
            val selectedType = AiProviderType.fromString(newValue.toString())

            baseUrlPref.text = selectedType.defaultBaseUrl
            modelPref.text = selectedType.defaultModel

            val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
            prefs.edit()
                .putString(AiManager.PREF_AI_BASE_URL, selectedType.defaultBaseUrl)
                .putString(AiManager.PREF_AI_MODEL, selectedType.defaultModel)
                .apply()

            updateViewsVisibility(selectedType)
            true
        }

        helpPref.setOnPreferenceClickListener {
            val type = AiProviderType.fromString(providerPref.value)
            if (type.helpUrl.isNotEmpty()) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(type.helpUrl)))
            }
            true
        }

        openEditorPref.setOnPreferenceClickListener {
            startActivity(Intent(activity, AiScriptEditorActivity::class.java))
            true
        }
    }

    private fun setupProviderList() {
        val types = AiProviderType.values()
        providerPref.entries = types.map { it.displayName }.toTypedArray()
        providerPref.entryValues = types.map { it.name }.toTypedArray()

        if (providerPref.value == null) {
            providerPref.value = AiProviderType.POLLINATIONS.name
        }
    }

    private fun updateViewsVisibility(type: AiProviderType = AiProviderType.fromString(providerPref.value)) {
        providerPref.summary = type.displayName
        baseUrlPref.summary = baseUrlPref.text ?: type.defaultBaseUrl
        modelPref.summary = modelPref.text ?: type.defaultModel
        apiKeyPref.summary = if (apiKeyPref.text.isNullOrBlank()) "Не задан" else "••••••••••••"

        val isScript = type == AiProviderType.CUSTOM_SCRIPT

        baseUrlPref.isEnabled = !isScript
        modelPref.isEnabled = !isScript
        apiKeyPref.isEnabled = !isScript
        helpPref.isEnabled = !isScript && type.helpUrl.isNotEmpty()
        openEditorPref.isEnabled = isScript

        openEditorPref.summary = if (isScript) "Нажмите, чтобы открыть палитру кирпичиков" else "Доступно только в режиме кастомного скрипта"
    }
}
