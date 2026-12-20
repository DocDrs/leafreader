package app.leafreader.fullscript
import kotlin.coroutines.CoroutineContext
/** Never links real AnalyzeRule or account/source objects to a JS interpreter. */
class ScriptBindings:HashMap<String,Any?>(){fun chainTo(a:org.htmlunit.corejs.javascript.TopLevel,b:String?=null){}}
fun buildScriptBindings(block:(ScriptBindings)->Unit)=ScriptBindings().also(block)
abstract class CompiledScript {abstract fun eval(scope:ScriptBindings,c:CoroutineContext):Any?}
