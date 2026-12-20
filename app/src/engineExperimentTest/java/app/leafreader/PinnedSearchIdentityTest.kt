package app.leafreader
import app.leafreader.fulllegado.data.entities.SearchBook
import app.leafreader.fulllegado.data.entities.BookSource
import app.leafreader.fulllegado.model.analyzeRule.*
import app.leafreader.fulllegado.model.webBook.BookList
import app.leafreader.webbook.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class PinnedSearchIdentityTest {
 @Test fun boundedModelKeepsOriginalUrlEqualityInsteadOfObjectOrTitleIdentity(){
  val a=SearchBook().apply{bookUrl="https://self-fixture.invalid/book";name="自写首本"}
  val b=SearchBook().apply{bookUrl=a.bookUrl;name="重复标题"}
  val c=SearchBook().apply{bookUrl="https://self-fixture.invalid/other";name=a.name}
  assertEquals(a,b);assertEquals(a.hashCode(),b.hashCode());assertNotEquals(a,c)
  assertEquals(listOf(a,c),linkedSetOf(a,b,c).toList())
 }
 @Test fun unchangedOriginalBookListSkipsBlankNamesKeepsFirstUrlThenReverses()=runBlocking {
  val f=JSONObject(javaClass.classLoader!!.getResourceAsStream("phase20-duplicate-search.json")!!.use{it.readBytes().toString(Charsets.UTF_8)})
  val raw=f.getJSONObject("definition");val rules=raw.getJSONObject("ruleSearch");val source=BookSource(raw.getString("bookSourceUrl"),raw.getString("bookSourceName"));source.search.bookList=rules.getString("bookList");source.search.name=rules.getString("name");source.search.author=rules.getString("author");source.search.bookUrl=rules.getString("bookUrl")
  var requests=0;val ctx=RuntimeContext(source.bookSourceUrl,object:RequestPort{override fun read(frame:RequestFrame):Reply{requests++;error("NO_HTTP")}})
  val url="https://self-fixture.invalid/search?q=self"
  val normal=RuntimeContext.run(ctx){runBlocking{BookList.analyzeBookList(source,RuleData(),AnalyzeUrl(url),url,f.getString("body"))}}
  assertEquals(1,normal.size);assertEquals("自写首本",normal.single().name);assertEquals("首位作者",normal.single().author)
  source.search.bookList="-.item"
  val reversed=RuntimeContext.run(ctx){runBlocking{BookList.analyzeBookList(source,RuleData(),AnalyzeUrl(url),url,f.getString("body")+f.getString("secondBook"))}}
  assertEquals(listOf("自写次本","自写首本"),reversed.map{it.name});assertEquals(0,requests)
 }
}
