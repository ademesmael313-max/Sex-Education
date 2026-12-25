package com.sexeducation.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText

/**
 * Settings: privacy app lock (PIN / fingerprint), discreet launcher icon,
 * app language (per-app locale), and the optional Gemini API key for AI
 * descriptions.
 */
class SettingsActivity : AppCompatActivity() {

    private val aiService = AiDescriptionService(this)
    private val translationService = TranslationService(this)

    @Deprecated("Deprecated in Java")
    override fun finish() {
        super.finish()
        // Pop the Z-depth pair: this screen lifts away from the viewer
        // while the feed returns to the front.
        ZDepthTransitions.popAfterFinish(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        findViewById<com.google.android.material.appbar.MaterialToolbar>(R.id.settingsToolbar)
            .setNavigationOnClickListener { finish() }

        // Version banner: makes it obvious when an update did not install.
        val versionName = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }
        findViewById<android.widget.TextView>(R.id.versionRow).text =
            getString(R.string.settings_version_row, versionName)

        val switchLock = findViewById<MaterialSwitch>(R.id.switchLock)
        val changePinButton = findViewById<com.google.android.material.button.MaterialButton>(R.id.changePinButton)
        val switchDiscreet = findViewById<MaterialSwitch>(R.id.switchDiscreet)
        val aiKeyButton = findViewById<com.google.android.material.button.MaterialButton>(R.id.aiKeyButton)
        val translateLanguageValue = findViewById<android.widget.TextView>(R.id.translateLanguageValue)
        val changeLanguageButton = findViewById<com.google.android.material.button.MaterialButton>(R.id.changeLanguageButton)

        Springy.on(changePinButton)
        Springy.on(aiKeyButton)
        Springy.on(changeLanguageButton)

        switchLock.isChecked = AppLock.isEnabled(this)
        changePinButton.visibility = if (switchLock.isChecked) android.view.View.VISIBLE else android.view.View.GONE

        switchLock.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                showSetPinDialog(onSaved = {
                    switchLock.isChecked = true
                    changePinButton.visibility = android.view.View.VISIBLE
                    AnimatedToast.show(this, R.string.pin_saved, AnimatedToast.Type.SUCCESS)
                }, onCancelled = { switchLock.isChecked = false })
            } else {
                showDisableDialog(onDisabled = {
                    changePinButton.visibility = android.view.View.GONE
                    AnimatedToast.show(this, R.string.pin_disabled)
                }, onCancelled = { switchLock.isChecked = true })
            }
        }

        changePinButton.setOnClickListener { showChangePinDialog() }

        // Privacy & safety: recents protection + quick exit button.
        val switchHideRecents =
            findViewById<MaterialSwitch>(R.id.switchHideRecents)
        switchHideRecents.isChecked = PrivacyPreferences.isRecentsHidden(this)
        switchHideRecents.setOnCheckedChangeListener { _, checked ->
            PrivacyPreferences.setRecentsHidden(this, checked)
        }
        val switchQuickExit =
            findViewById<MaterialSwitch>(R.id.switchQuickExit)
        switchQuickExit.isChecked = PrivacyPreferences.isQuickExitEnabled(this)
        switchQuickExit.setOnCheckedChangeListener { _, checked ->
            PrivacyPreferences.setQuickExitEnabled(this, checked)
        }

        switchDiscreet.isChecked = isDiscreetEnabled()
        switchDiscreet.setOnCheckedChangeListener { _, checked ->
            setDiscreetEnabled(checked)
            AnimatedToast.show(this, R.string.settings_discreet_toast)
        }

        aiKeyButton.setOnClickListener { showAiKeyDialog() }

        // Send diagnostic report (device info + last crash) for troubleshooting.
        val diagnosticsButton =
            findViewById<com.google.android.material.button.MaterialButton>(R.id.diagnosticsButton)
        Springy.on(diagnosticsButton)
        diagnosticsButton.setOnClickListener {
            val report = CrashReporter.diagnostics(this)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Sex Education diagnostic report")
                putExtra(Intent.EXTRA_TEXT, report)
            }
            try {
                startActivity(Intent.createChooser(intent, getString(R.string.settings_diagnostics)))
            } catch (e: Exception) {
                // No share target available.
            }
        }

        val switchDataSaver = findViewById<MaterialSwitch>(R.id.switchDataSaver)
        switchDataSaver.isChecked = AppSettings.isDataSaver(this)
        switchDataSaver.setOnCheckedChangeListener { _, checked ->
            AppSettings.setDataSaver(this, checked)
        }

        // --- app language (per-app locale, works even on older Androids) ---
        val appLanguageValue = findViewById<android.widget.TextView>(R.id.appLanguageValue)
        val changeAppLanguageButton =
            findViewById<com.google.android.material.button.MaterialButton>(R.id.changeAppLanguageButton)

        fun currentLanguageIndex(): Int {
            val locales = AppCompatDelegate.getApplicationLocales()
            return when {
                locales.isEmpty -> 0 // system default
                locales[0]?.language == "am" -> 2
                else -> 1 // english
            }
        }

        fun refreshLanguage() {
            appLanguageValue.text = when (currentLanguageIndex()) {
                2 -> getString(R.string.language_amharic)
                1 -> getString(R.string.language_english)
                else -> getString(R.string.language_system_default)
            }
        }

        fun applyLanguage(index: Int) {
            val locales = when (index) {
                2 -> LocaleListCompat.forLanguageTags("am")
                1 -> LocaleListCompat.forLanguageTags("en")
                else -> LocaleListCompat.getEmptyLocaleList()
            }
            AppCompatDelegate.setApplicationLocales(locales)
            refreshLanguage()
        }

        refreshLanguage()
        Springy.on(changeAppLanguageButton)
        changeAppLanguageButton.setOnClickListener {
            val options = arrayOf(
                getString(R.string.language_system_default),
                getString(R.string.language_english),
                getString(R.string.language_amharic)
            )
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.pick_app_language)
                .setSingleChoiceItems(options, currentLanguageIndex()) { dialog, which ->
                    applyLanguage(which)
                    dialog.dismiss()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        fun refreshLanguageValue() {
            translateLanguageValue.text =
                translationService.languageName(translationService.targetLanguage())
        }
        refreshLanguageValue()
        changeLanguageButton.setOnClickListener { showLanguagePicker { refreshLanguageValue() } }
    }

    // --- discreet icon ------------------------------------------------------

    private fun isDiscreetEnabled(): Boolean =
        getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_DISCREET, false)

    private fun setDiscreetEnabled(enabled: Boolean) {
        getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_DISCREET, enabled).apply()

        val pm = packageManager
        pm.setComponentEnabledSetting(
            ComponentName(this, "$packageName.ALIAS_HEART"),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            ComponentName(this, "$packageName.ALIAS_NOTES"),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }

    // --- PIN dialogs --------------------------------------------------------

    private fun showSetPinDialog(onSaved: () -> Unit, onCancelled: () -> Unit) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_pin, null)
        val newPin = view.findViewById<TextInputEditText>(R.id.pinNewInput)
        val confirmPin = view.findViewById<TextInputEditText>(R.id.pinConfirmInput)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_lock)
            .setView(view)
            .setPositiveButton(R.string.save) { _, _ ->
                val new = newPin.text?.toString().orEmpty()
                val confirm = confirmPin.text?.toString().orEmpty()
                when {
                    new.length != 4 || !new.all { it.isDigit() } ->
                        toast(R.string.pin_invalid)
                    new != confirm ->
                        toast(R.string.pin_mismatch)
                    else -> {
                        AppLock.setPin(this, new)
                        AppLock.unlocked = true
                        onSaved()
                    }
                }
            }
            .setNegativeButton(R.string.cancel) { _, _ -> onCancelled() }
            .show()
    }

    private fun showDisableDialog(onDisabled: () -> Unit, onCancelled: () -> Unit) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_pin, null)
        view.findViewById<android.view.View>(R.id.pinNewLayout).visibility = android.view.View.GONE
        view.findViewById<android.view.View>(R.id.pinConfirmLayout).visibility = android.view.View.GONE
        val current = view.findViewById<TextInputEditText>(R.id.pinCurrentInput)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_lock)
            .setView(view)
            .setPositiveButton(R.string.remove) { _, _ ->
                if (AppLock.verify(this, current.text?.toString().orEmpty())) {
                    AppLock.disable(this)
                    onDisabled()
                } else {
                    toast(R.string.pin_bad)
                }
            }
            .setNegativeButton(R.string.cancel) { _, _ -> onCancelled() }
            .show()
    }

    private fun showChangePinDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_pin, null)
        val current = view.findViewById<TextInputEditText>(R.id.pinCurrentInput)
        val newPin = view.findViewById<TextInputEditText>(R.id.pinNewInput)
        val confirmPin = view.findViewById<TextInputEditText>(R.id.pinConfirmInput)

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_change_pin)
            .setView(view)
            .setPositiveButton(R.string.save) { _, _ ->
                val cur = current.text?.toString().orEmpty()
                val new = newPin.text?.toString().orEmpty()
                val confirm = confirmPin.text?.toString().orEmpty()
                when {
                    !AppLock.verify(this, cur) -> toast(R.string.pin_bad)
                    new.length != 4 || !new.all { it.isDigit() } -> toast(R.string.pin_invalid)
                    new != confirm -> toast(R.string.pin_mismatch)
                    else -> AppLock.setPin(this, new)
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showLanguagePicker(onChanged: () -> Unit) {
        val languages = translationService.languages()
        val names = languages.map { "${it.nativeName} · ${it.englishName}" }.toTypedArray()
        val current = translationService.targetLanguage()
        val currentIndex = languages.indexOfFirst { it.code == current }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.pick_language)
            .setSingleChoiceItems(names, currentIndex) { dialog, which ->
                translationService.setTargetLanguage(languages[which].code)
                onChanged()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showAiKeyDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_ai_settings, null)
        val input = view.findViewById<TextInputEditText>(R.id.apiKeyInput)
        input.setText(aiService.apiKey().orEmpty())

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ai_settings_title)
            .setView(view)
            .setPositiveButton(R.string.save) { _, _ ->
                aiService.saveApiKey(input.text?.toString())
            }
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.ai_settings_get_key) { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
            }
            .show()
    }

    private fun toast(resId: Int) = AnimatedToast.show(this, resId)

    companion object {
        private const val SETTINGS_PREFS = "settings"
        private const val KEY_DISCREET = "discreet"
    }
}
