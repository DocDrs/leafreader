package app.leafreader
import app.leafreader.data.*
import org.json.*
import java.util.concurrent.CopyOnWriteArrayList

/** Self-authored response table. Never opens a socket or accepts a credential. */
internal class GplRegistryFixture {
 var offline=false;var failBody=false;val calls=CopyOnWriteArrayList<String>()
 val text="这段自写内容用于直接核心接入后的分页、缓存和原位置续读。".repeat(90)
 val rules=JSONObject().put("bookSourceName","自写 GPL 声明式源").put("bookSourceUrl","https://gpl-fixture.invalid/catalog/").put("searchUrl","search?q={{key}}")
  .put("ruleSearch",JSONObject().put("bookList",".item").put("name",".name@text").put("bookUrl","a@href"))
  .put("ruleBookInfo",JSONObject().put("init","@put:{n:'[property$=book_name]@content',toc:'a.toc@href',kind:'[property~=category|status]@content'}").put("name","@get:{n}").put("intro","@get:{kind}").put("tocUrl","@get:{toc}"))
  .put("ruleToc",JSONObject().put("chapterList","-.chapters li").put("chapterName","a@text||span.volume@text").put("chapterUrl","a@href").put("isVolume",".volume@text").put("nextTocUrl",".next@href"))
  .put("ruleContent",JSONObject().put("content","#body@html").put("nextContentUrl",".next@href").put("replaceRegex","广告##"))
 val wire=WireTransport{u,method,headers,body,_->
  check(!offline){"offline request forbidden"};check(method=="GET"&&body==null&&headers.keys.none{it.equals("Cookie",true)||it.equals("Authorization",true)})
  calls+=u.path+(u.rawQuery?.let{"?$it"}?:"")
  if(failBody&&u.path.endsWith("/c1"))WireResponse(500,byteArrayOf(),"text/html")else{
   val html=when {
    u.path.endsWith("/search")->"<article class=item><h2 class=name>自写核心书</h2><a href='book/one'>详情</a></article>"
    u.path.endsWith("/book/one")->"<meta property=book_name content='自写核心书'><meta property=category content='自写分类'><meta property=status content='完结'><a class=toc href='?toc=1'>目录</a>".let{base->when(u.rawQuery){"toc=1"->"<ul class=chapters><li><a href='../c2'>第二章</a></li></ul><a class=next href='?toc=2'>后页</a>";"toc=2"->"<ul class=chapters><li><a href='../c1'>第一章</a></li><li><span class=volume>第一卷</span></li></ul>";else->base}}
    u.path.endsWith("/c1")->if(u.rawQuery=="part=2")"<div id=body>自写后页正文。</div><a class=next href='c2'>下一章</a>"else"<div id=body>前<a/>$text<br>广告</div><a class=next href='?part=2'>后页</a>"
    u.path.endsWith("/c2")->"<div id=body>自写第二章。</div>"
    else->error("Unexpected fixture URL")
   };WireResponse(200,html.toByteArray(),"text/html; charset=utf-8")
  }
 }
}
