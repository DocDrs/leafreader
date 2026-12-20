package app.leafreader.fulllegado.data
import app.leafreader.fulllegado.data.entities.*
object appDb {val bookChapterDao=ChapterDao()}
class ChapterDao {fun getChapter(b:String,i:Int):BookChapter?=null;fun getChapterList(b:String)=emptyList<BookChapter>()}
