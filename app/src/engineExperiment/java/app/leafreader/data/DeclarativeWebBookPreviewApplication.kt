package app.leafreader.data

import android.app.Application
import app.leafreader.offline.AndroidConnectionState
import app.leafreader.webbook.isolated.AndroidWebBookRuntime
import java.io.File

/** Ordinary process startup, enabled only in the isolated preview APK. */
class DeclarativeWebBookPreviewApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        LegadoRuntimeRegistry.install(DeclarativeWebBookPreview())
    }
}
internal class DeclarativeWebBookPreview : LegadoRuntimePlugin {
    override fun review(input: String, rights: Boolean) = LegadoRules.review(input, rights)
    override fun create(app: Application, definition: LegadoDefinition): IndependentBookSource? {
        if (!eligible(definition)) return null
        val searchMode = DeclarativeSearchTemplate.mode(
            definition.config.getString("searchUrl"), definition.config.getString("bookSourceUrl")
        ) ?: return null
        if (File(app.noBackupFilesDir, "legado-text-v1/${definition.id}").exists()) return null
        val scope = LegadoOrigin.scope(definition.config.getString("bookSourceUrl"))
        return OfficialWebBookSource(app, definition, AndroidConnectionState(app), LegadoHttp(scope),
            anonymousGetOnly = searchMode == DeclarativeSearchMode.QUERY, boundedChapterCleanup = true, engineFactory = { rules, requests ->
                AndroidWebBookRuntime(app, rules, requests, officialRequests = searchMode.officialRequests, allowCompiledPrograms = false)
            })
    }
    companion object {
        private val forbidden = Regex("""(?i)@js\b|<js\b|@put\s*:|@get\s*:|webview|javascript\s*:|\{\s*["']""")
        private val groups = setOf("ruleSearch", "ruleBookInfo", "ruleToc", "ruleContent")
        internal fun eligible(d: LegadoDefinition): Boolean {
            if (!d.retainedRights || d.usesGplCore || d.anonymousSession == true || d.json.toByteArray().size > 32768) return false
            val j = d.config
            if (DeclarativeSearchTemplate.mode(j.optString("searchUrl"), j.optString("bookSourceUrl")) == null) return false
            if (j.keys().asSequence().any { it !in groups && it !in setOf("bookSourceName","bookSourceUrl","searchUrl") }) return false
            for (group in groups) {
                val rules = j.optJSONObject(group) ?: return false
                for (field in rules.keys()) {
                    val expression = rules.opt(field) as? String ?: return false
                    if (group == "ruleContent" && field == "replaceRegex") {
                        if (!DeclarativeChapterCleanup.supported(expression)) return false
                        continue
                    }
                    // The pinned WebBook runtime already handles these next-page selectors.
                    val paginationField = group == "ruleToc" && field == "nextTocUrl" ||
                        group == "ruleContent" && field == "nextContentUrl"
                    if ((!paginationField && field !in setOf("bookList","name","author","bookUrl","coverUrl","intro","chapterList","chapterName","chapterUrl","content","tocUrl")) ||
                        forbidden.containsMatchIn(expression)) return false
                }
            }
            return LegadoRules.review(d.json, true).let { it.rejected.isEmpty() && it.accepted.singleOrNull()?.json == d.json }
        }
    }
}
