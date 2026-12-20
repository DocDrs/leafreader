package app.leafreader
import app.leafreader.data.*
import org.json.*
import java.util.concurrent.CopyOnWriteArrayList

/** Self-authored metadata and bodies. WireTransport never opens a socket. */
internal class DeclarativeStateFixture {
 val base="https://state-fixture.invalid/catalog/"
 var failSecondToc=false;var offline=false
 val calls=CopyOnWriteArrayList<String>()
 val text="这段自写正文用于验证安全声明式状态和分页。".repeat(65)
 val rules=JSONObject().put("bookSourceName","自写状态源").put("bookSourceUrl",base).put("searchUrl","search?q={{key}}")
  .put("ruleSearch",JSONObject().put("bookList","$.absent||$.items[*]").put("name","@put:{detail:'$.detail',tag:'$.tag'}$.name").put("author","@get:{tag}").put("bookUrl","@get:{detail}"))
  .put("ruleBookInfo",JSONObject().put("init","@put:{toc:'$.toc'}$.data").put("name","$.name").put("author","$.author").put("intro","@get:{tag}").put("tocUrl","@get:{toc}"))
  .put("ruleToc",JSONObject().put("chapterList","$.missing||$.chapters[*]").put("chapterName","@put:{href:'$.url',hint:'$.hint'}$.title").put("chapterUrl","@get:{href}").put("nextTocUrl","$.next"))
  .put("ruleContent",JSONObject().put("content","@put:{page:'$.next',body:'$.text'}@get:{hint}: @get:{body}").put("nextContentUrl","@get:{page}"))
 val wire=WireTransport{u,method,headers,body,_->
  check(!offline){"No offline transport call"};check(method=="GET"&&body==null&&headers.keys.none{it.equals("Cookie",true)||it.equals("Authorization",true)})
  calls+=u.path+(u.rawQuery?.let{"?$it"}?:"")
  val key=u.path+(u.rawQuery?.let{"?$it"}?:"")
  if(failSecondToc&&u.rawQuery=="contents=2")WireResponse(500,byteArrayOf(),"application/json")else{
   val value=when {
    u.path.endsWith("/search")->JSONObject().put("items",JSONArray().put(JSONObject().put("name","自写甲").put("tag","甲资料").put("detail","books/one")).put(JSONObject().put("name","自写乙").put("tag","乙资料").put("detail","books/two")))
    u.path.endsWith("/books/one")||u.path.endsWith("/books/two")->if(u.rawQuery?.startsWith("contents=")==true){val second=u.rawQuery=="contents=2";JSONObject().put("next",if(second)""else"?contents=2").put("chapters",JSONArray().put(JSONObject().put("title",if(second)"第二章"else"第一章").put("url",if(second)"../chapter/2"else"../chapter/1").put("hint",if(second)"二"else"一")))}else JSONObject().put("toc","?contents=1").put("data",JSONObject().put("name",if(u.path.endsWith("one"))"自写详情甲"else"自写详情乙").put("author","自写作者"))
    u.path.endsWith("/chapter/1")->JSONObject().put("text",if(u.rawQuery=="page=2")"自写第二分页"else text).put("next",if(u.rawQuery=="page=2")""else"?page=2")
    u.path.endsWith("/chapter/2")->JSONObject().put("text","自写第二章").put("next","")
    else->error("Unexpected self fixture request")
   };WireResponse(200,value.toString().toByteArray(),"application/json; charset=utf-8")
  }
 }
}
