package app.leafreader.webbook.shared
import org.htmlunit.corejs.javascript.*

/** The pinned binding class receives only these data/Native JS objects, never an App/Java host wrapper. */
object PlainBinding {
 fun wrap(value:Any?):Any?=when(value){null,is String,is Boolean,is Number->value;is NativeObject,is NativeArray,is BaseFunction,is TopLevel->value;else->error("HOST_BINDING_DENIED")}
}
object RhinoScriptEngine {fun initialize(){check(Context.getCurrentContext()!=null){"BOUNDED_CONTEXT_REQUIRED"}}}
