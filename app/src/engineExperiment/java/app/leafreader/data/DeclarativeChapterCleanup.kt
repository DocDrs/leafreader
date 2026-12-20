package app.leafreader.data

import org.json.JSONObject

/** Anonymous preview subset: one validated, bounded source-level deletion, after page assembly. */
internal object DeclarativeChapterCleanup {
    fun supported(rule: String): Boolean {
        val pattern = rule.removePrefix("##")
        if (pattern == rule || pattern.isBlank() || pattern.startsWith('#') || pattern.contains("##")) return false
        return runCatching { SafeClean.validate(rule, "ruleContent.replaceRegex") }.isSuccess
    }

    fun takeFrom(config: JSONObject): String? {
        val rule = config.optJSONObject("ruleContent")?.remove("replaceRegex") ?: return null
        require(rule is String && supported(rule))
        return rule
    }

    fun apply(joined: String, rule: String?): String {
        if (rule == null) return joined
        require(joined.length <= 1024 * 1024)
        val trimmed = joined.lineSequence().joinToString("\n") { it.trim() }
        return SafeClean.apply(trimmed, rule)
    }
}