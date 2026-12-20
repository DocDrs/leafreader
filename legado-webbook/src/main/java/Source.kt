package app.leafreader.fulllegado.help.source
import app.leafreader.fulllegado.data.entities.*
import kotlin.coroutines.CoroutineContext
fun BaseSource.getShareScope(c:CoroutineContext):org.htmlunit.corejs.javascript.TopLevel?=null
fun BaseSource.getSharedGlobalStateKey():String?=null
fun BookSource.getBookType()=0
fun BookSource.exploreKindsJson()=""

object SuppressSourceNavigation:kotlin.coroutines.AbstractCoroutineContextElement(Key){object Key:kotlin.coroutines.CoroutineContext.Key<SuppressSourceNavigation>}
