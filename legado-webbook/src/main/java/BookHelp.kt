package app.leafreader.fulllegado.help.book
import app.leafreader.fulllegado.data.entities.*
object BookHelp {fun formatBookName(s:String)=s.trim();fun formatBookAuthor(s:String)=s.trim();fun saveContent(a:BookSource,b:Book,c:BookChapter,d:String,token:ContentToken?=null,saveChapterMetadata:Boolean=false):Boolean=error("SAVE_HOST_DISABLED");fun contentSaveToken(b:Book,c:BookChapter)=ContentToken();fun getContent(b:Book,c:BookChapter,t:ContentToken):String?=null}
val Book.isWebFile:Boolean get()=false
val Book.isAudio:Boolean get()=false
val Book.isVideo:Boolean get()=false
val Book.isOnLineTxt:Boolean get()=false
fun Book.simulatedTotalChapterNum():Int=totalChapterNum
class ContentProcessor {fun getTitleReplaceRules()=emptyList<String>();companion object{fun get(b:Book)=ContentProcessor()}}

class ContentToken(val version:Long=0)
fun Book.addType(value:Int){type=value}
fun Book.removeAllBookType(){type=0}
