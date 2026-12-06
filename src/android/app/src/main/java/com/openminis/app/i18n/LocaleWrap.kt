package com.openminis.app.i18n

import android.content.Context
import android.content.res.Configuration
import android.view.View
import java.util.Locale

/**
 * 语言跟随系统，不再有应用内切语言。
 *
 * 原来这里按 Settings → Appearance → Language 里存的 `KEY_LANGUAGE`
 * 给 pre-Tiramisu 设备强行换语言；语言入口已彻底删除
 * （AppearanceScreen 的 Language 一节、languageOptions、
 * MainActivity.applySavedLanguage 全删），所以 wrap() 不再读任何
 * 语言偏好、不再改 Configuration.locales。
 *
 * 唯一保留的职责是 [forceLtr]：布局永远左到右（见下）。每个
 * Activity 仍在 attachBaseContext 里调 wrap()，调用点不用动。
 */
object LocaleWrap {

    /**
     * 只做左到右保护：RTL 配置时返回一个强制 LTR 的 Context，
     * 其它情况原样返回 [base]。不碰语言、不读偏好。
     */
    fun wrap(base: Context): Context = forceLtr(base)

    /**
     * Keep the UI laid out left-to-right in every configuration.
     *
     * 中文-only: no RTL language ships any more, so this is a belt-and-
     * suspenders guard for a stray RTL system configuration, not a live
     * language path. Only an RTL configuration is touched, so other
     * configurations get [base] back unchanged. The override is otherwise
     * empty (Configuration() is fully unset; fontScale is cleared
     * explicitly), so it cannot pin font size, orientation, night mode or
     * screen size at their attach-time values.
     *
     * [Locale.SIMPLIFIED_CHINESE] is used as the LTR stand-in locale (any
     * LTR locale would do); it only supplies the layout direction.
     */
    private fun forceLtr(base: Context): Context {
        if (base.resources.configuration.layoutDirection != View.LAYOUT_DIRECTION_RTL) return base
        val ltr = Configuration().apply {
            fontScale = 0f
            setLayoutDirection(Locale.SIMPLIFIED_CHINESE)
        }
        return base.createConfigurationContext(ltr)
    }
}
