package app.leafreader.data

import java.net.URI
import java.util.Locale

/** Normal-preview search split. Only plain anonymous GET templates can select the query lane. */
internal enum class DeclarativeSearchMode(val officialRequests: Boolean) { PATH(true), QUERY(false) }

internal object DeclarativeSearchTemplate {
    private const val KEY = "{{key}}"
    private val pathKey = Regex("""^/[A-Za-z0-9/_-]*\{\{key\}\}[A-Za-z0-9/_-]*$""")
    private val literalPath = Regex("""[A-Za-z0-9/_.~-]+""")
    private val name = Regex("""[A-Za-z][A-Za-z0-9_.~-]{0,39}""")
    private val value = Regex("""[A-Za-z0-9_.~+-]*""")
    private val secretNames = setOf(
        "token", "accesstoken", "refreshtoken", "authorization", "auth",
        "apikey", "secret", "password", "passwd", "username", "account", "cookie",
        "session", "sessionid", "signature", "sign", "credential", "credentials"
    )

    fun mode(raw: String, source: String): DeclarativeSearchMode? {
        // Preserve the pre-existing official AnalyzeUrl path lane exactly.
        if (pathKey.matches(raw)) return DeclarativeSearchMode.PATH
        if (raw.length !in 1..2048 || raw.count { it == '?' } != 1) return null
        val target = raw.substringBefore('?')
        val pairs = raw.substringAfter('?').split('&')
        if (pairs.size !in 1..8 || target.startsWith("//")) return null
        val targetPath = if (target.startsWith("https://")) {
            val uri = runCatching { URI(target) }.getOrNull() ?: return null
            if (uri.host.isNullOrBlank() || uri.rawUserInfo != null || uri.rawFragment != null ||
                uri.port !in -1..65535 || uri.port == 0) return null
            uri.rawPath.orEmpty()
        } else target
        if (!literalPath.matches(targetPath) || "//" in targetPath ||
            targetPath.split('/').any { it == "." || it == ".." }) return null

        val names = mutableSetOf<String>()
        var keys = 0
        for (pair in pairs) {
            if (pair.count { it == '=' } != 1) return null
            val field = pair.substringBefore('=')
            if (!name.matches(field)) return null
            val folded = field.lowercase(Locale.ROOT)
            val foldedAlnum = folded.filter { it.isLetterOrDigit() }
            if (!names.add(folded) || foldedAlnum in secretNames) return null
            val template = pair.substringAfter('=')
            val count = template.windowed(KEY.length).count { it == KEY }
            if (foldedAlnum == "key" && count != 1) return null
            if (!value.matches(template.replace(KEY, ""))) return null
            keys += count
        }
        if (keys != 1) return null

        // Do not change source identity or re-encode a resolved descriptor. This is the
        // same parent-side compiler and origin check that the query-lane worker will use.
        return runCatching {
            val scope = LegadoOrigin.scope(source)
            val plan = LegadoRequest.plan(raw, scope, "栖 页&分隔=测试#100%", 1, sourceIdentity = source)
            require(plan.uri.scheme == "https" && plan.method == "GET" && plan.body == null &&
                plan.headers.isEmpty() && plan.retries == 0 && !plan.resetAnonymousSession)
            DeclarativeSearchMode.QUERY
        }.getOrNull()
    }
}
