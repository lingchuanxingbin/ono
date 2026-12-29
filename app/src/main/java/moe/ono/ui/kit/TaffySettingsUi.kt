package moe.ono.ui.kit

import moe.ono.config.ConfigManager

/**
 * Rollback switch for the settings shell. The new native shell is the default;
 * the legacy Material preference screen remains reachable from 调试.
 */
object TaffySettingsUi {
    private const val KEY_LEGACY_SETTINGS = "ui_legacy_settings"

    fun isLegacy(): Boolean =
        ConfigManager.getDefaultConfig().getBooleanOrFalse(KEY_LEGACY_SETTINGS)

    fun setLegacy(legacy: Boolean) {
        ConfigManager.getDefaultConfig().edit()
            .putBoolean(KEY_LEGACY_SETTINGS, legacy)
            .apply()
    }
}
