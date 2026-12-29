package moe.ono.ui.kit

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import moe.ono.BuildConfig
import moe.ono.R
import moe.ono.activity.OUOSettingActivity
import moe.ono.config.ConfigManager
import moe.ono.config.SettingItem
import moe.ono.config.getDynamicClickableSettings
import moe.ono.config.getDynamicSwitchSettings
import moe.ono.constants.Constants.PrekCfgXXX
import moe.ono.constants.Constants.PrekEnableLog
import moe.ono.constants.Constants.PrekSendFakeFile
import moe.ono.dexkit.TargetManager
import moe.ono.hooks.base.util.Toasts
import moe.ono.ui.theme.OnoPalette
import moe.ono.ui.theme.OnoStyle
import moe.ono.ui.theme.OnoTokens
import moe.ono.util.Utils
import moe.ono.util.Utils.convertTimestampToDate

/** Root and category settings rendered with the taffy kit. */
class TaffySettingsPage(
    private val activity: Activity,
    private val pageTitle: String?,
    private val pageSubtitle: String?,
    style: OnoStyle = OnoStyle.TAFFY
) {
    val palette: OnoPalette = OnoTokens.palette(activity, style)
    private val column: LinearLayout
    val root: FrameLayout

    init {
        val frame = FrameLayout(activity).apply { setBackgroundColor(palette.background) }
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        column = TaffyUi.boundedColumn(activity, 560).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                TaffyUi.dp(activity, 16),
                TaffyUi.dp(activity, 10),
                TaffyUi.dp(activity, 16),
                TaffyUi.dp(activity, 34)
            )
        }
        scroll.addView(column, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_HORIZONTAL
        ))
        frame.addView(scroll, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        root = frame
        if (pageTitle == null) populateRoot() else populateGroup(pageTitle)
    }

    private fun marginParams(top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = TaffyUi.dp(activity, top)
            bottomMargin = TaffyUi.dp(activity, bottom)
        }

    private fun populateRoot() {
        column.addView(
            TaffyUi.hero(
                activity,
                palette,
                title = "塔菲 · ONO",
                subtitle = "QQ, Now with Superpowers",
                badge = "🍬 糖分补给站 · 今天也要甜甜的",
                avatar = true
            ),
            marginParams(bottom = 12)
        )

        // Keep the avatar full colour: only icon tiles are tinted by the kit.
        val sugarCard = TaffyUi.card(activity, palette)
        val sugarRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = TaffyUi.dp(activity, 62)
            setPadding(
                TaffyUi.dp(activity, 10),
                TaffyUi.dp(activity, 8),
                TaffyUi.dp(activity, 10),
                TaffyUi.dp(activity, 8)
            )
            background = TaffyUi.ripple(
                activity,
                Color.TRANSPARENT,
                palette.surfacePressed,
                16f
            )
            setOnClickListener { TaffyUi.showSugarSign(activity, palette) }
        }
        sugarRow.addView(TaffyUi.circleImage(activity, R.drawable.taffy_face, 46), LinearLayout.LayoutParams(
            TaffyUi.dp(activity, 46), TaffyUi.dp(activity, 46)
        ).apply { rightMargin = TaffyUi.dp(activity, 12) })
        val sugarLabels = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        sugarLabels.addView(TaffyUi.text(activity, "今日糖分签", 15f, palette.textPrimary, bold = true))
        sugarLabels.addView(TaffyUi.text(activity, "点击抽取今日糖分", 12f, palette.textSecondary).apply {
            setPadding(0, TaffyUi.dp(activity, 4), 0, 0)
        })
        sugarRow.addView(sugarLabels)
        sugarRow.addView(TaffyUi.text(activity, "›", 22f, palette.accentStrong, bold = true).apply {
            setPadding(TaffyUi.dp(activity, 8), 0, TaffyUi.dp(activity, 2), 0)
        })
        sugarCard.addView(sugarRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        column.addView(sugarCard, marginParams(bottom = 2))

        val categories = arrayOf(
            Triple("聊天与消息", "防撤回、消息增强与聊天功能", R.drawable.ic_twotone_message_24),
            Triple("资料卡", "资料卡扩展信息", R.drawable.ic_profile),
            Triple("优化与修复", "稳定性与兼容修复", R.drawable.ic_baseline_auto_fix_high_24),
            Triple("美化", "TG 风格与外观", R.drawable.ic_baseline_border_color_24),
            Triple("开发者选项", "调试与实验功能", R.drawable.ic_baseline_developer_mode_24),
            Triple("娱乐功能", "趣味玩法", R.drawable.ic_baseline_free_breakfast_24),
            Triple("Sigma", "实验性能力，请谨慎使用", R.drawable.ic_sigma)
        )
        val settings = TaffyUi.addSection(column, activity, palette, "设定")
        for ((name, summary, icon) in categories) {
            TaffyUi.addRow(
                settings, activity, palette,
                title = name,
                summary = summary,
                iconRes = icon,
                trailing = "›",
                trailingColor = palette.accentStrong,
                onClick = { openGroup(name) }
            )
        }

        val debug = TaffyUi.addSection(column, activity, palette, "调试")
        TaffyUi.addToggleRow(
            debug, activity, palette,
            title = "日志记录",
            summary = "反馈问题前请开启日志记录",
            checked = ConfigManager.getDefaultConfig().getBooleanOrFalse(PrekEnableLog),
            iconRes = R.drawable.ic_baseline_border_color_24
        ) { enabled ->
            ConfigManager.getDefaultConfig().edit().putBoolean(PrekEnableLog, enabled).apply()
        }
        TaffyUi.addToggleRow(
            debug, activity, palette,
            title = "经典设置页（回退）",
            summary = "回到原来的 Material 设置页",
            checked = TaffySettingsUi.isLegacy()
        ) { enabled ->
            TaffySettingsUi.setLegacy(enabled)
            activity.recreate()
        }
        TaffyUi.addRow(
            debug, activity, palette,
            title = "重新适配宿主",
            summary = "清除方法签名缓存，重启 QQ 后重新查找",
            trailing = "执行",
            trailingColor = palette.danger,
            onClick = {
                TaffyUi.confirm(
                    activity,
                    palette,
                    title = "确定重新适配宿主吗？",
                    message = "这会清除现有方法签名缓存并重新查找，可能需要一些时间。",
                    positive = "重新适配"
                ) {
                    Toasts.info(activity, "重启QQ生效")
                    TargetManager.removeAllMethodSignature()
                    TargetManager.setIsNeedFindTarget(true)
                }
            }
        )

        val compat = TaffyUi.addSection(column, activity, palette, "兼容")
        val labels = activity.resources.getStringArray(R.array.hook_priority)
        val values = activity.resources.getStringArray(R.array.hook_priority_values)
        val currentPriority = ConfigManager.getDefaultConfig().getInt(PrekCfgXXX + "hook_priority", 50)
        val priorityIndex = values.indexOfFirst { it.toIntOrNull() == currentPriority }
            .takeIf { it >= 0 } ?: 1
        TaffyUi.addRow(
            compat, activity, palette,
            title = "XC_MethodHook 优先级",
            summary = "数值越大越先执行",
            trailing = labels.getOrElse(priorityIndex) { labels.firstOrNull() ?: "默认" },
            onClick = {
                TaffyUi.choose(
                    activity, palette, "XC_MethodHook 优先级", labels, priorityIndex
                ) { selected ->
                    values.getOrNull(selected)?.toIntOrNull()?.let { value ->
                        ConfigManager.getDefaultConfig().edit()
                            .putInt(PrekCfgXXX + "hook_priority", value)
                            .apply()
                        activity.recreate()
                    }
                }
            }
        )

        val about = TaffyUi.addSection(column, activity, palette, "关于")
        TaffyUi.addRow(
            about, activity, palette,
            title = "版本",
            trailing = BuildConfig.VERSION_NAME,
            trailingColor = palette.textSecondary
        )
        TaffyUi.addRow(
            about, activity, palette,
            title = "编译时间",
            trailing = convertTimestampToDate(BuildConfig.BUILD_TIMESTAMP),
            trailingColor = palette.textSecondary
        )
        TaffyUi.addRow(
            about, activity, palette,
            title = "Build UUID",
            summary = BuildConfig.BUILD_UUID
        )
        TaffyUi.addRow(
            about, activity, palette,
            title = "GitHub",
            summary = "@cwuom/ono",
            iconRes = R.drawable.ic_github,
            trailing = "›",
            trailingColor = palette.accentStrong,
            onClick = { Utils.jump(activity, "https://github.com/cwuom/ono") }
        )
        TaffyUi.addRow(
            about, activity, palette,
            title = "Telegram",
            summary = "@ouom_pub",
            iconRes = R.drawable.ic_telegram,
            trailing = "›",
            trailingColor = palette.accentStrong,
            onClick = { Utils.jump(activity, "https://t.me/ouom_pub") }
        )

        column.addView(
            TaffyUi.footer(activity, palette, "永雏塔菲 · 糖分补给站 🍬"),
            marginParams(top = 22)
        )
    }

    private fun populateGroup(group: String) {
        column.addView(
            TaffyUi.hero(
                activity,
                palette,
                title = group,
                subtitle = pageSubtitle ?: "点按行切换，改动立即写入配置",
                badge = "🍬 设置分组",
                showBack = true,
                onBack = { activity.finish() }
            ),
            marginParams(bottom = 2)
        )

        val switches = getDynamicSwitchSettings().filter { it.t == group }
        val clickables = getDynamicClickableSettings().filter { it.t == group }
        val hasFakeFile = group == "娱乐功能"
        if (switches.isEmpty() && clickables.isEmpty() && !hasFakeFile) {
            val empty = TaffyUi.addSection(column, activity, palette, "功能")
            TaffyUi.addRow(empty, activity, palette, title = "该分组暂无可用设置")
            return
        }

        val card = TaffyUi.addSection(column, activity, palette, "功能")
        for (settingItem in switches) {
            addSwitch(settingItem, card)
        }
        for (settingItem in clickables) {
            TaffyUi.addRow(
                card, activity, palette,
                title = settingItem.title,
                summary = settingItem.summary,
                iconRes = settingItem.iconResId,
                trailing = "›",
                trailingColor = palette.accentStrong,
                onClick = { SettingsActions.activate(activity, settingItem, false) }
            )
        }
        if (hasFakeFile) {
            TaffyUi.addToggleRow(
                card, activity, palette,
                title = "发送假文件",
                summary = "此选项需要配合“聊天与消息/快捷菜单”使用",
                checked = ConfigManager.getDefaultConfig().getBooleanOrFalse(PrekSendFakeFile)
            ) { enabled ->
                ConfigManager.getDefaultConfig().edit()
                    .putBoolean(PrekSendFakeFile, enabled)
                    .apply()
            }
        }
    }

    private fun addSwitch(settingItem: SettingItem, card: LinearLayout) {
        TaffyUi.addToggleRow(
            card, activity, palette,
            title = settingItem.title,
            summary = settingItem.summary,
            checked = settingItem.isSwitch,
            iconRes = settingItem.iconResId
        ) { enabled ->
            SettingsActions.applySwitch(settingItem, enabled)
        }
    }

    private fun openGroup(group: String) {
        val intent = Intent(activity, OUOSettingActivity::class.java).apply {
            putExtra("title", group)
            if (group == "Sigma") {
                putExtra("subtitle", "此窗口内的功能存在一定风险和争议，请谨慎使用")
            }
        }
        activity.startActivity(intent)
    }
}
