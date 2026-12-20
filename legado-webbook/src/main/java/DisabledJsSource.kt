package app.leafreader.fulllegado.model.jsSource
import app.leafreader.fulllegado.data.entities.*
object JsSourceBook{
 suspend fun searchAwait(s:BookSource,key:String,page:Int?,filter:((String,String,String?)->Boolean)?):ArrayList<SearchBook> = error("JS_SOURCE_PLUGIN_DISABLED")
 suspend fun exploreAwait(s:BookSource,url:String,page:Int?):ArrayList<SearchBook> = error("EXPLORE_PLUGIN_DISABLED")
 suspend fun getBookInfoAwait(s:BookSource,b:Book,canReName:Boolean):Book=error("JS_SOURCE_PLUGIN_DISABLED")
 suspend fun getChapterListAwait(s:BookSource,b:Book):Result<List<BookChapter>> = error("JS_SOURCE_PLUGIN_DISABLED")
 suspend fun getContentAwait(s:BookSource,b:Book,c:BookChapter,next:String?,save:Boolean):String=error("JS_SOURCE_PLUGIN_DISABLED")
 suspend fun getContentBatchAwait(s:BookSource,b:Book,c:List<BookChapter>):List<BookChapter> = error("JS_SOURCE_PLUGIN_DISABLED")
}
