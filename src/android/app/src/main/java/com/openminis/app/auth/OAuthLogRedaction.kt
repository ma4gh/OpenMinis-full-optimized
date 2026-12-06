package com.openminis.app.auth

/**
 * [T-android-oauth-log-redact] Log-safe renderings of OAuth secrets.
 *
 * App log files are exported with bug reports, so an authorization code, PKCE
 * verifier, `state`, device/user code or access/refresh token must never reach
 * them verbatim. Callers log [secret] (length + first 4 chars, enough to tell
 * two values apart when diagnosing a mismatch) or [url] for a redirect/request
 * line whose query string carries such values.
 *
 * Pure Kotlin (no android.*) so it is unit-testable on the JVM.
 */
object OAuthLogRedaction {

    /** Query parameters whose values are credentials or one-time secrets. */
    private val SECRET_PARAMS = listOf(
        "code", "state", "code_verifier", "code_challenge",
        "access_token", "refresh_token", "id_token", "token",
        "key", "api_key", "client_secret", "user_code", "device_code",
    )

    private val PARAM_REGEX = Regex(
        "(?<=[?&#])(" + SECRET_PARAMS.joinToString("|") { Regex.escape(it) } + ")=([^&#\\s]*)",
    )

    /** Values shorter than this are shown as length only — 4 chars of a 6-char value is most of it. */
    private const val MIN_LEN_FOR_PREFIX = 8

    /** `<len=N prefix=abcd…>`; never more than the first 4 chars. */
    fun secret(value: String?): String {
        if (value == null) return "<null>"
        if (value.length < MIN_LEN_FOR_PREFIX) return "<len=${value.length}>"
        return "<len=${value.length} prefix=${value.take(4)}…>"
    }

    /**
     * [T-android-oauth-log-redact] JSON members whose values are credentials: a token
     * endpoint's response carries them, and it used to be logged verbatim.
     * Covers the union of the old OAuthManager.sanitizeBody regex and the URL
     * params above (device_code / user_code were in the former only).
     */
    private val SECRET_JSON = Regex(
        "(\"(?:access_token|refresh_token|id_token|token|code|code_verifier|state|client_secret|api_key|key|device_code|user_code)\"\\s*:\\s*)\"((?:[^\"\\\\]|\\\\.)*)\"",
    )

    /** [body] with every secret JSON string value replaced by its length only. */
    fun jsonBody(body: String?): String {
        if (body == null) return "<null>"
        return SECRET_JSON.replace(body) { m -> "${m.groupValues[1]}\"<len=${m.groupValues[2].length}>\"" }
    }

    /**
     * Form-encoded (`key=value&…`) bodies: same secret params as [SECRET_PARAMS],
     * longest first so `api_key` wins over `key` and `access_token` over `token`.
     * Token endpoints take form bodies (`grant_type=…&code=…&client_secret=…`),
     * and those values are just as live as the JSON ones.
     */
    private val FORM_SECRET_REGEX = Regex(
        "(^|[?&])(" + SECRET_PARAMS.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } + ")=([^&\\s]*)",
    )

    /** [body] with every secret form value replaced by its length only. */
    fun formBody(body: String?): String {
        if (body == null) return "<null>"
        return FORM_SECRET_REGEX.replace(body) { m -> "${m.groupValues[1]}${m.groupValues[2]}=<len=${m.groupValues[3].length}>" }
    }

    /** Replaces the value of every secret-bearing query/fragment parameter in [url] with [secret]. */
    fun url(url: String?): String {
        if (url == null) return "<null>"
        return PARAM_REGEX.replace(url) { m -> "${m.groupValues[1]}=${secret(m.groupValues[2])}" }
    }
}
