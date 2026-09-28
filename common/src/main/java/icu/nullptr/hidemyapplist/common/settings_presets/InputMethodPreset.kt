package icu.nullptr.hidemyapplist.common.settings_presets

import android.provider.Settings
import icu.nullptr.hidemyapplist.common.Constants

class InputMethodPreset : BasePreset(NAME) {
    companion object {
        const val NAME = "input_method"

        private const val GBOARD_COMPONENT =
            "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME"
        private const val ENABLED_INPUT_METHODS = "enabled_input_methods"
    }

    override val settingsKVPairs = listOf(
        ReplacementItem(
            Settings.Secure.DEFAULT_INPUT_METHOD,
            GBOARD_COMPONENT,
            Constants.SETTINGS_SECURE,
        ),
        ReplacementItem(
            ENABLED_INPUT_METHODS,
            GBOARD_COMPONENT,
            Constants.SETTINGS_SECURE,
        ),
        ReplacementItem(
            Settings.Secure.TTS_DEFAULT_SYNTH,
            "com.google.android.tts",
            Constants.SETTINGS_SECURE,
        ),
    )
}
