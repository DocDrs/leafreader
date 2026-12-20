package app.leafreader.fulllegado.model
import app.leafreader.fulllegado.data.entities.*
import kotlin.coroutines.CoroutineContext
object Debug {val callback:Any?=null;fun log(vararg a:Any?,state:Int=0){}}
class BatchContentContext(a:BookSource,b:Book,val chapters:List<BookChapter>,c:CoroutineContext,d:Any?){fun close(){};fun missingChapters()=chapters;fun savedCount()=0}
object SharedJsScope {fun getCryptoScope(o:Any,c:CoroutineContext):org.htmlunit.corejs.javascript.TopLevel?=null}
