package app.leafreader.webbook
import app.leafreader.fulllegado.data.entities.*
/** Plain models and bounded state; implementations may run the whole stage in the isolated service. */
interface WebBookRuntime {
 val officialRequests:Boolean get()=false
 suspend fun search(key:String,page:Int=1):List<Book>
 suspend fun details(book:Book):Book
 suspend fun chapters(book:Book):List<BookChapter>
 suspend fun content(book:Book,chapter:BookChapter,nextChapterUrl:String?):String
 fun encodeBook(book:Book):String=runtimeJson.toJson(book)
 fun decodeBook(raw:String):Book=runtimeJson.fromJson(raw,Book::class.java)
 fun encodeChapter(chapter:BookChapter):String=runtimeJson.toJson(chapter)
 fun decodeChapter(raw:String):BookChapter=runtimeJson.fromJson(raw,BookChapter::class.java)
 fun sourceState():Map<String,String>
 fun restoreSourceState(state:Map<String,String>)
}
