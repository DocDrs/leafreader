package app.leafreader.fulllegado.help
import app.leafreader.fulllegado.data.entities.*
import app.leafreader.fulllegado.model.BatchContentContext
object CacheManager
interface JsExtensions {fun getSource():BaseSource?;fun getBatchContext():BatchContentContext?;fun getTag():String?;fun ajax(url:Any):String?;fun log(s:String){} }
class ConcurrentRateLimiter(s:BookSource){fun getConcurrentRecord(){}}
