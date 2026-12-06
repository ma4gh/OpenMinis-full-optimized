package com.openminis.app.speech

import java.util.Locale

/**
 * [T-android-tts-locale GH#324] Decides which [Locale] the system TTS engine
 * should speak a given piece of text in.
 *
 * ## The bug this replaces
 *
 * `TextToSpeechManager.autoDetectAndSetLanguage` was a two-way branch:
 *
 * ```
 * val locale = if (HAN_REGEX.containsMatchIn(text)) SIMPLIFIED_CHINESE else Locale.US
 * ```
 *
 * Han characters got Chinese; **everything else got US English**. Spanish,
 * German, French, Russian, Japanese, Korean, Croatian and every other shipped
 * language was read aloud by an American English voice, which for es/de/hr is
 * not an accent but genuinely unintelligible. Reported as GH#324.
 *
 * Critically, that branch ran on EVERY utterance and consulted nothing but the
 * text's script — not the app's UI language, not the system locale. So no
 * amount of localisation work could fix it: shipping `values-es` changes which
 * strings the UI renders, and changes nothing about which voice speaks them.
 *
 * ## Why the UI language is the DEFAULT, and not text detection
 *
 * Reliable natural-language identification needs a real model (ML Kit's
 * language-id, or similar); this project has no such dependency and adding one
 * to pick a TTS voice would be disproportionate. More importantly, statistical
 * detection is least reliable exactly where TTS needs it most — short replies
 * ("Vale.", "Danke!", "OK") carry almost no signal, and a wrong guess is the
 * same disaster we are fixing.
 *
 * Script is different: it is decidable from the characters themselves with no
 * model and no ambiguity, so scripts that identify a language (Han, Kana,
 * Hangul, Cyrillic, Greek, Thai, Hebrew, Arabic, Devanagari) are honoured
 * first. For Latin script — where es/de/fr/hr/pt/… are mutually
 * indistinguishable without a model — the best available evidence is the
 * language the user chose for the app, which is also what they are almost
 * certainly reading and conversing in.
 *
 * Everything here is pure: no Android types, so it is unit-testable.
 */
object TtsLocaleResolver {

    /**
     * Scripts that identify a language on sight.
     *
     * 中文-only: only Han is kept. Kana, Hangul, Cyrillic, Greek, Thai,
     * Hebrew, Arabic and Devanagari used to map to ja/ko/ru/el/th/he/ar/hi
     * and were removed with the rest of the non-Chinese languages.
     *
     * Deliberately NOT here: Latin (shared by ~40 of the world's languages)
     * and Han-vs-Kana overlap, handled below.
     */
    private val HAN = Regex("[\\u4e00-\\u9fff\\u3400-\\u4dbf]")

    /**
     * Resolve the locale for [text].
     *
     * 中文-only (2026-12-06 language cleanup): every tier resolves to
     * Chinese. The app ships no other language, the soul reply language
     * is auto/zh, and the recognizer is Chinese-only, so a TTS voice in
     * any other language would speak Chinese text with the wrong voice.
     *
     * @param appLanguageTag always null now: the app has no in-app language
     *   setting any more (language follows the system entirely). The
     *   parameter stays so existing callers and tests keep compiling; it
     *   is treated exactly like "follow system". A legacy non-Chinese tag
     *   (e.g. "es" from an old install) resolves to Chinese, not to that
     *   language.
     * @param systemLocale the device default, used when the app follows the
     *   system. Only honoured when it is Chinese; any other system locale
     *   resolves to Chinese.
     *
     * Resolution order ([T-android-tts-locale-priority], set by the user):
     *   1. the app's UI language — the default, and the tier the user asked to
     *      be authoritative (now always Chinese);
     *   2. a Han script in the text (zh), consulted only when no app
     *      language is set;
     *   3. the system locale, when Chinese;
     *   4. [Locale.SIMPLIFIED_CHINESE] as the final backstop.
     *
     * A tier ABOVE all of these lives in [TextToSpeechManager]: an explicitly
     * chosen voice (`preferredVoiceName`) or an explicit `setLanguage` call
     * wins outright and never reaches this resolver.
     */
    fun resolve(
        text: String,
        appLanguageTag: String?,
        systemLocale: Locale = Locale.getDefault(),
    ): Locale {
        // [T-android-tts-locale-priority] App UI language FIRST.
        //
        // 中文-only: the app language is always Chinese now. A parsed tag
        // is honoured only when it is Chinese; a legacy tag for a removed
        // language falls through to Chinese instead of that language.
        parseTag(appLanguageTag)?.let { if (it.language == "zh") return it }

        // Script detection is the FALLBACK, not the default. It applies only
        // when no app language is set (follow-system). Only Han identifies
        // Chinese; every other script falls through to the system tier.
        scriptLocale(text)?.let { return it }

        // The system locale is honoured only when it is Chinese — the app
        // ships no other language, so speaking in the system language on a
        // non-Chinese device would read Chinese replies in the wrong voice.
        // A system locale with no language at all (possible on odd ROMs) is
        // useless to the engine — fall through rather than hand it garbage.
        if (systemLocale.language == "zh") return systemLocale
        return Locale.SIMPLIFIED_CHINESE
    }

    /**
     * The locale implied by the text's script, or null when the script
     * does not identify Chinese (Latin, kana, Hangul, Cyrillic, digits,
     * punctuation, emoji only). 中文-only: only Han maps to a locale now;
     * other scripts used to map to their languages (ja/ko/ru/…) and were
     * removed with the rest of the non-Chinese languages.
     */
    fun scriptLocale(text: String): Locale? {
        if (text.isBlank()) return null
        if (HAN.containsMatchIn(text)) return Locale.SIMPLIFIED_CHINESE
        return null
    }

    /**
     * Parse a tag the way the Appearance picker used to store it.
     *
     * Mirrors `LocaleWrap.parseLocale`: bare codes (`zh`) go through the
     * `Locale(code)` constructor, anything with a separator (`zh-Hant`,
     * `pt-BR`) through `forLanguageTag`.
     *
     * Indonesian is deliberately NOT special-cased. Android normalises the tag
     * to the legacy `in` internally while the JVM reports `id` (and maps
     * `Locale("in")` back to `id`) — verified, not assumed, after a test that
     * asserted one spelling failed on the other platform. Either code reaches
     * the same voice data, so forcing a spelling here would only encode a
     * platform difference that does not affect the outcome.
     */
    fun parseTag(tag: String?): Locale? {
        val code = tag?.trim().orEmpty()
        if (code.isEmpty()) return null
        return runCatching {
            if ('-' in code || '_' in code) {
                Locale.forLanguageTag(code.replace('_', '-'))
            } else {
                Locale(code)
            }
        }.getOrNull()?.takeIf { it.language.isNotBlank() }
    }

    /**
     * Progressively less specific candidates to hand the engine, most specific
     * first.
     *
     * A device may have `es` voice data but not `es-MX`, or `pt` but not
     * `pt-BR`. Trying the region-qualified form and then the bare language is
     * what turns "no exact match" into "close enough voice" instead of the
     * silent fallback to whatever was set last — which, before this change,
     * meant English.
     */
    fun candidates(locale: Locale): List<Locale> {
        val out = LinkedHashSet<Locale>()
        out.add(locale)
        if (locale.country.isNotBlank() || locale.variant.isNotBlank()) {
            out.add(Locale(locale.language))
        }
        return out.toList()
    }
}
