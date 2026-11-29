package icu.nullptr.hidemyapplist.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import icu.nullptr.hidemyapplist.common.JsonConfig
import icu.nullptr.hidemyapplist.service.ConfigManager

class AppSettingsViewModel(val pack: Pack) : ViewModel() {

    class Factory(private val pack: Pack) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(AppSettingsViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return AppSettingsViewModel(pack) as T
            } else throw IllegalArgumentException("Unknown ViewModel class")
        }
    }

    class Pack(
        val app: String,
        var enabled: Boolean,
        val mode: Int,
        val bulkApps: Array<String>?,
        val config: JsonConfig.AppConfig,
        val customSubtitle: String?,
        val configLoaded: Boolean = ConfigManager.isLoaded,
    )
}
