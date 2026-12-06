package com.openminis.app.ui.chat

import java.util.Locale

/**
 * Shared system prompt for session title generation. Used by BOTH the auto
 * path (ChatViewModel.generateSessionTitleIfNeeded) and the manual Regenerate
 * path (SessionListViewModel.regenerateTitle) so the two never drift. Matches
 * iOS callSubModelForTitle's system prompt verbatim.
 *
 * Callers pass this as the bare `systemPrompt`; for OAuth Anthropic instances
 * AnthropicProvider.resolveSystemPrompt force-prepends the Claude Code prefix
 * block at the provider layer (and strips a caller-supplied one), so callers
 * do NOT need to prepend it themselves.
 */
internal const val TITLE_GEN_SYSTEM_PROMPT: String =
    "You generate concise titles for conversations. You MUST respond with a single valid JSON object: {\"title\": \"...\", \"category\": \"...\"}. No other text."

/**
 * Build the bilingual language directive appended to the title-generation
 * user prompt so the model produces a title in the user's UI language even
 * when the conversation contents are in another language.
 *
 * Resolution: `Locale.getDefault()` — the app does not currently expose an
 * in-app language override. If parsing the locale ever fails, falls back to
 * "zh-Hans" / "简体中文" rather than throwing, so title generation never breaks
 * over a malformed locale. The app is Chinese-only now (resConfigs zh/zh-rTW),
 * so the directive is always Chinese; a non-Chinese system locale still yields
 * a Chinese title.
 */
internal fun titleLanguageDirective(locale: Locale = Locale.getDefault()): String {
    val (code, human) = resolveTitleLanguageCode(locale)
    return buildString {
        append("\n\n")
        append("The user's app interface language is \"").append(code)
            .append("\" (").append(human).append("). Generate the title primarily in this language. ")
        append("If the conversation content is in a different language, you may keep proper nouns ")
        append("from it, but the overall title language should match the interface language.\n")
        append("用户的 App 界面语言是 \"").append(code).append("\"（").append(human).append("）。")
        append("请优先使用该语言生成标题。如果对话内容是其他语言，可保留专有名词，但标题整体语言应与界面语言一致。")
    }
}

private fun resolveTitleLanguageCode(locale: Locale): Pair<String, String> {
    return try {
        val lang = locale.language
        // Distinguish Simplified vs Traditional Chinese — both render as "zh"
        // bare, but title style differs meaningfully between them.
        if (lang == "zh") {
            val script = locale.script
            val region = locale.country
            val isTraditional = script.equals("Hant", ignoreCase = true)
                || region in setOf("TW", "HK", "MO")
            return if (isTraditional) "zh-Hant" to "繁體中文 / Traditional Chinese"
            else "zh-Hans" to "简体中文 / Simplified Chinese"
        }
        // 中文-only：界面语言永远是中文；系统语言不是中文时也按简体中文出标题。
        "zh-Hans" to "简体中文 / Simplified Chinese"
    } catch (_: Exception) {
        "zh-Hans" to "简体中文 / Simplified Chinese"
    }
}
