package org.structured_barebone.data.client

private const val MASK = "***"

/** Not the names of exceptions: "TokenExpiredException: reason" in a stack trace is no secret. */
private const val SECRET_NAMES =
    "(?![\\w-]*(?:Exception|Error)\\b)[\\w-]*(?:password|passwd|secret|token|credential|signature|api[_-]?key)[\\w-]*"

/**
 * Applied in this order; every rule keeps the names, so an entry stays useful. A look-behind lets a match begin only
 * where a word begins, and strings are read in runs: otherwise one long text blocks the caller or overflows the stack.
 */
private val rules: List<Pair<Regex, String>> = listOf(
    // The JSON parser quotes the text it could not read, which can be any user data.
    Regex("""JSON input:[\s\S]*?(?=\n\s*at |$)""") to "JSON input: $MASK",
    // Header lines: the whole value, whatever its scheme.
    Regex("""\b((?:proxy-)?authorization|(?:set-)?cookie)\b("?\s*[:=]\s*).+""", RegexOption.IGNORE_CASE) to "$1$2$MASK",
    Regex("""\b(bearer|basic)\s+[\w.~+/=-]{8,}""", RegexOption.IGNORE_CASE) to "$1 $MASK",
    // Signed URLs, e-mail addresses, search texts and one-time codes are all query values, or stand behind the "#".
    Regex("""([?&#][^=&#\s"']+)=[^&#\s"'<>\]]*""") to "$1=$MASK",
    Regex("""(://)[^/@\s"']+@""") to "$1$MASK@",
    // "password": "...", password=..., accessToken: ...
    Regex("""("?(?<![\w-])$SECRET_NAMES"?\s*[:=]\s*)(?:"[^"\\]*(?:\\.[^"\\]*)*"|[^\s,;&"'(){}\[\]]+)""", RegexOption.IGNORE_CASE) to "$1$MASK",
    // A signed token (JWT) in any other place.
    Regex("""\beyJ[\w-]+\.[\w-]+(?:\.[\w-]*)?""") to MASK,
    Regex("""(?<![\w.+-])[\w.+-]+(?:@|%40)[\w-]+(?:\.[\w-]+)*\.[A-Za-z]{2,}""") to MASK,
)

/**
 * Masks what must never reach a log: credentials, tokens, cookies, e-mail addresses and every value in the query or
 * the fragment of a URL. It knows shapes, not meanings, so do not log personal data or response bodies in the first place.
 */
internal fun redactSecrets(text: String): String =
    rules.fold(text) { redacted, (pattern, replacement) -> pattern.replace(redacted, replacement) }
