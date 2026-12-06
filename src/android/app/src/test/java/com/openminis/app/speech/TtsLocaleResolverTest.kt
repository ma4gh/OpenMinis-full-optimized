package com.openminis.app.speech

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [T-android-tts-locale GH#324] 中文-only (2026-12-06 language cleanup):
 * the TTS voice must always be Chinese. The app ships no other language,
 * so every tier of the resolver — app language, script, system locale,
 * final backstop — resolves to [Locale.SIMPLIFIED_CHINESE].
 *
 * This file used to pin the old multi-language behaviour (es/de/fr/hr/ru/
 * ja/ko … spoken in their own voices, Locale.US as the backstop). Those
 * languages were deleted with the rest of the non-Chinese languages, so
 * those assertions were rewritten, not kept: a resolver that returned
 * Spanish for a Spanish tag would now be a bug, not a feature.
 */
class TtsLocaleResolverTest {

    // ---- every tier resolves to Chinese ------------------------------------

    /** A Chinese app language resolves to Chinese. */
    @Test
    fun `chinese text with the app in chinese is spoken in chinese`() {
        val l = TtsLocaleResolver.resolve("你好，今天过得怎么样？", appLanguageTag = "zh")
        assertEquals("zh", l.language)
        assertEquals(Locale.SIMPLIFIED_CHINESE, l)
    }

    /** A legacy non-Chinese app-language tag resolves to Chinese, not to that language. */
    @Test
    fun `a legacy non-chinese app language tag resolves to chinese`() {
        for (tag in listOf("es", "de", "fr", "hr", "en", "pt-BR", "ja")) {
            assertEquals(
                "tag $tag must not be spoken in its own language any more",
                "zh",
                TtsLocaleResolver.resolve("你好", appLanguageTag = tag).language,
            )
        }
    }

    /**
     * Script detection survives as a FALLBACK, but only for Han: with no app
     * language chosen (follow-system) and an unusable system locale, Chinese
     * text is still spoken in Chinese.
     */
    @Test
    fun `han script still decides when no app language is set`() {
        val l = TtsLocaleResolver.resolve(
            "你好，今天过得怎么样？",
            appLanguageTag = null,
            systemLocale = Locale(""),
        )
        assertEquals("zh", l.language)
    }

    /** Non-Han scripts no longer select their language — they fall through to Chinese. */
    @Test
    fun `non-han scripts no longer select their language`() {
        val texts = listOf(
            "今日はいい天気ですね", // Japanese (kana + kanji)
            "カタカナのテスト",
            "안녕하세요, 오늘 어떠세요?", // Korean
            "Привет, как дела?", // Russian
            "Γεια σου, τι κάνεις;", // Greek
            "สวัสดีครับ สบายดีไหม", // Thai
            "Hola, ¿cómo estás hoy?", // Spanish (Latin)
            "Hello there", // English (Latin)
        )
        for (text in texts) {
            assertEquals(
                text,
                "zh",
                TtsLocaleResolver.resolve(text, null, systemLocale = Locale("")).language,
            )
        }
    }

    /**
     * The full chain in one test: app language > (script) > system > backstop,
     * and every tier lands on Chinese.
     */
    @Test
    fun `the documented priority chain holds end to end, all chinese`() {
        // app language (Chinese) beats both script and system
        assertEquals(
            "zh",
            TtsLocaleResolver.resolve("你好", appLanguageTag = "zh", systemLocale = Locale.JAPAN).language,
        )
        // legacy app language -> Chinese, even for non-Chinese text
        assertEquals(
            "zh",
            TtsLocaleResolver.resolve("你好", appLanguageTag = "hr", systemLocale = Locale.JAPAN).language,
        )
        // no app language -> Han script
        assertEquals(
            "zh",
            TtsLocaleResolver.resolve("你好", appLanguageTag = "", systemLocale = Locale("")).language,
        )
        // no app language, no script, Chinese system -> system
        assertEquals(
            Locale.SIMPLIFIED_CHINESE,
            TtsLocaleResolver.resolve("Bonjour", appLanguageTag = "", systemLocale = Locale.SIMPLIFIED_CHINESE),
        )
        // no app language, no script, non-Chinese system -> Chinese backstop
        assertEquals(
            Locale.SIMPLIFIED_CHINESE,
            TtsLocaleResolver.resolve("Bonjour", appLanguageTag = "", systemLocale = Locale.FRANCE),
        )
        // nothing at all -> Chinese backstop (was Locale.US)
        assertEquals(
            Locale.SIMPLIFIED_CHINESE,
            TtsLocaleResolver.resolve("Hello", appLanguageTag = null, systemLocale = Locale("")),
        )
    }

    /** Latin script identifies nothing on its own. */
    @Test
    fun `latin script yields no script locale`() {
        assertNull(TtsLocaleResolver.scriptLocale("Hola, buenos días"))
        assertNull(TtsLocaleResolver.scriptLocale("Hello there"))
        assertNull(TtsLocaleResolver.scriptLocale("12345 !!! 🎉"))
        assertNull(TtsLocaleResolver.scriptLocale("   "))
    }

    /** Non-Han scripts yield no script locale either. */
    @Test
    fun `non-han scripts yield no script locale`() {
        assertNull(TtsLocaleResolver.scriptLocale("今日はいい天気ですね"))
        assertNull(TtsLocaleResolver.scriptLocale("안녕하세요"))
        assertNull(TtsLocaleResolver.scriptLocale("Привет, как дела?"))
    }

    /** Han script still yields Chinese. */
    @Test
    fun `han script yields chinese`() {
        assertEquals(Locale.SIMPLIFIED_CHINESE, TtsLocaleResolver.scriptLocale("你好，今天过得怎么样？"))
    }

    // ---- fallback chain ---------------------------------------------------

    /** "Follow system" (empty tag) with a Chinese system uses the system locale. */
    @Test
    fun `following a chinese system uses the system locale`() {
        val l = TtsLocaleResolver.resolve("你好", appLanguageTag = "", systemLocale = Locale.SIMPLIFIED_CHINESE)
        assertEquals(Locale.SIMPLIFIED_CHINESE, l)
    }

    /** "Follow system" with a non-Chinese system resolves to Chinese, not the system language. */
    @Test
    fun `following a non-chinese system resolves to chinese`() {
        val l = TtsLocaleResolver.resolve("Guten Tag", appLanguageTag = "", systemLocale = Locale.GERMANY)
        assertEquals(Locale.SIMPLIFIED_CHINESE, l)
    }

    /** Null tag behaves the same as empty. */
    @Test
    fun `a null app language falls through to the system tier`() {
        val l = TtsLocaleResolver.resolve("你好", appLanguageTag = null, systemLocale = Locale.SIMPLIFIED_CHINESE)
        assertEquals(Locale.SIMPLIFIED_CHINESE, l)
    }

    /** A system locale with no language at all must not be handed to the engine. */
    @Test
    fun `an empty system locale falls through to the chinese backstop`() {
        assertEquals(
            Locale.SIMPLIFIED_CHINESE,
            TtsLocaleResolver.resolve("Hello", appLanguageTag = null, systemLocale = Locale("")),
        )
    }

    // ---- tag parsing ------------------------------------------------------

    @Test
    fun `tags are parsed the way the picker stores them`() {
        assertEquals("zh", TtsLocaleResolver.parseTag("zh")?.language)
        assertEquals("zh", TtsLocaleResolver.parseTag("zh-Hant")?.language)
        assertEquals("Hant", TtsLocaleResolver.parseTag("zh-Hant")?.script)
        assertEquals("BR", TtsLocaleResolver.parseTag("pt-BR")?.country)
        assertNull(TtsLocaleResolver.parseTag(""))
        assertNull(TtsLocaleResolver.parseTag("   "))
        assertNull(TtsLocaleResolver.parseTag(null))
    }

    /**
     * Indonesian round-trips to SOMETHING the engine can use, whichever of the
     * two codes the platform prefers.
     *
     * This test originally asserted `"in"` — the legacy code Android
     * normalises to — and failed on the JVM, which reports `"id"` (and maps
     * `Locale("in")` to `id`, i.e. the opposite direction). The two platforms
     * genuinely disagree, so pinning either spelling would make the suite
     * assert a portability claim that is false on one of them. What actually
     * matters for TTS is that the tag parses to a usable language at all.
     */
    @Test
    fun `indonesian parses to a usable language on either platform`() {
        val l = TtsLocaleResolver.parseTag("id")
        assertEquals(true, l != null && l.language.isNotBlank())
        assertEquals(true, l!!.language == "id" || l.language == "in")
    }

    // ---- availability degradation ----------------------------------------

    /**
     * A device may have `zh` voice data but not `zh-TW`. Offering the bare
     * language as a second candidate is what turns "no exact match" into a
     * usable voice instead of silently keeping whatever was set last.
     */
    @Test
    fun `candidates degrade from region-qualified to bare language`() {
        assertEquals(
            listOf(Locale("zh", "TW"), Locale("zh")),
            TtsLocaleResolver.candidates(Locale("zh", "TW")),
        )
    }

    /** A bare language offers exactly one candidate — no pointless retry. */
    @Test
    fun `a bare language yields a single candidate`() {
        assertEquals(listOf(Locale("zh")), TtsLocaleResolver.candidates(Locale("zh")))
    }
}
