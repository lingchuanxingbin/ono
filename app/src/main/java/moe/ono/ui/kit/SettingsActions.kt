package moe.ono.ui.kit

import android.content.Context
import moe.ono.config.ConfigManager
import moe.ono.config.SettingItem
import moe.ono.constants.Constants.PrekXXX
import moe.ono.creator.center.ClickableFunctionDialog.showCFGDialogMessageEncryptor
import moe.ono.creator.center.ClickableFunctionDialog.showCFGDialogQQBubbleRedirect
import moe.ono.creator.center.ClickableFunctionDialog.showCFGDialogQQMessageTracker
import moe.ono.creator.center.ClickableFunctionDialog.showCFGDialogQQPacketHelperEntry
import moe.ono.creator.center.ClickableFunctionDialog.showCFGDialogSelfMessageReactor
import moe.ono.creator.center.ClickableFunctionDialog.showCFGDialogStickerPanelEntry
import moe.ono.creator.center.ClickableFunctionDialog.showCFGDialogSurnamePredictor
import moe.ono.hooks._base.BaseClickableFunctionHookItem
import moe.ono.hooks._base.BaseSwitchFunctionHookItem
import moe.ono.hooks._core.factory.HookItemFactory.getItem
import moe.ono.hooks.item.chat.BottomShortcutMenu
import moe.ono.hooks.item.chat.MessageEncryptor
import moe.ono.hooks.item.chat.QQBubbleRedirect
import moe.ono.hooks.item.chat.SelfMessageReactor
import moe.ono.hooks.item.chat.StickerPanelEntry
import moe.ono.hooks.item.developer.QQPacketHelperEntry
import moe.ono.hooks.item.entertainment.FuckSport
import moe.ono.hooks.item.sigma.QQMessageTracker
import moe.ono.hooks.item.sigma.QQSurnamePredictor

/** Shared bridge between the legacy Preference screens and the native kit. */
object SettingsActions {
    fun applySwitch(settingItem: SettingItem, enabled: Boolean) {
        ConfigManager.getDefaultConfig().edit()
            .putBoolean("$PrekXXX${settingItem.path}", enabled)
            .apply()
        val item = getItem(settingItem.clazz::class.java)
        if (item is BaseSwitchFunctionHookItem) {
            item.isEnabled = enabled
            if (enabled) item.startLoad()
        }
    }

    fun activate(context: Context, settingItem: SettingItem, checked: Boolean) {
        val item = getItem(settingItem.clazz::class.java)
        if (item is BaseSwitchFunctionHookItem) {
            applySwitch(settingItem, checked)
            return
        }
        if (item is BaseClickableFunctionHookItem) {
            openClickable(context, item)
        }
    }

    fun openClickable(context: Context, item: BaseClickableFunctionHookItem) {
        when (item.path) {
            getItem(QQSurnamePredictor::class.java).path -> {
                showCFGDialogSurnamePredictor(item, context)
            }
            getItem(StickerPanelEntry::class.java).path -> {
                showCFGDialogStickerPanelEntry(item, context)
            }
            getItem(QQMessageTracker::class.java).path -> {
                showCFGDialogQQMessageTracker(item, context)
            }
            getItem(SelfMessageReactor::class.java).path -> {
                showCFGDialogSelfMessageReactor(item, context)
            }
            getItem(MessageEncryptor::class.java).path -> {
                showCFGDialogMessageEncryptor(item, context)
            }
            getItem(QQBubbleRedirect::class.java).path -> {
                showCFGDialogQQBubbleRedirect(item, context)
            }
            getItem(QQPacketHelperEntry::class.java).path -> {
                showCFGDialogQQPacketHelperEntry(item, context)
            }
            getItem(FuckSport::class.java).path -> {
                FuckSport.showDialog(context)
            }
            getItem(BottomShortcutMenu::class.java).path -> {
                BottomShortcutMenu.showCFGDialog(context)
            }
            else -> {
                item.onClick(context)
            }
        }
    }
}
