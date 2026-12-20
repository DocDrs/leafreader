package app.leafreader
import android.content.Context
import app.leafreader.data.*
import app.leafreader.offline.ConnectionState
import app.leafreader.webbook.*
import app.leafreader.webbook.isolated.*
import org.json.*

/** All programs, HTTP payloads and resource aliases are self-authored. No community code is executed. */
internal class OfficialRequestContextFixture(val slot:String="A") {
 val programs=ApprovedWebBookPrograms.code
 val library=ApprovedWebBookPrograms.sharedLibrary
 var offline=false
 val requests=mutableListOf<JSONObject>()
 val text="自写上下文正文，保持原生分页和位置。".repeat(100)
 val rules=JSONObject().put("_engine","official-webbook-experiment-v1").put("bookSourceName","自写请求上下文$slot").put("bookSourceUrl","https://self-fixture.invalid/#$slot")
 .put("searchUrl","/search?q={{${programs.getValue("request-counter")}}}&page=<1,2>").put("jsLib",library)
 .put("ruleSearch",JSONObject().put("bookList","@js:"+programs.getValue("shared-search")).put("name","name").put("bookUrl","url"))
 .put("ruleBookInfo",JSONObject().put("init","@js:"+programs.getValue("shared-details")).put("tocUrl","toc"))
 .put("ruleToc",JSONObject().put("chapterList","@js:"+programs.getValue("shared-toc")).put("chapterName","title").put("chapterUrl","url"))
 .put("ruleContent",JSONObject().put("content","@js:"+programs.getValue("shared-content")).put("nextContentUrl","@js:"+programs.getValue("shared-next")))
 val definition get()=LegadoDefinition(ApprovedWebBookPlugin.canonical(rules),true)
 val network=object:ConnectionState{override val online get()=!offline;override val wifi get()=!offline}
 val wire=WireTransport{u,m,h,b,_->check(!offline);check(h.keys.none{it.equals("Cookie",true)||it.equals("Authorization",true)});requests+=JSONObject().put("url",u.toString()).put("method",m).put("body",b?.toString(Charsets.UTF_8).orEmpty())
  val response=when(u.path){
   "/search"->{check(java.net.URLDecoder.decode(u.rawQuery.substringAfter("q=").substringBefore('&'),"UTF-8")=="中文 +");"{\"items\":[{\"name\":\"自写甲\",\"url\":\"/book/a\"},{\"name\":\"自写乙\",\"url\":\"/book/b\"}]}"}
   "/book/a","/book/b"->"<a class=toc href='/toc'>目录</a>"
   "/toc"->"{\"chapters\":[{\"title\":\"第一章\",\"url\":\"/c1\"},{\"title\":\"第二章\",\"url\":\"/c2\"}]}"
   "/c1"->{if(u.rawQuery=="part=2"){check(m=="POST");check(JSONObject(b!!.toString(Charsets.UTF_8)).getString("part")=="2");JSONObject().put("body","第二页。$slot").put("next","/c2").toString()}else JSONObject().put("body",text).put("next","?part=2,"+JSONObject().put("method","POST").put("headers",JSONObject().put("Content-Type","application/json")).put("body",JSONObject().put("part","2"))).toString()}
   "/c2"->JSONObject().put("body","第二章。$slot").put("next","").toString()
   else->error("NOT_OWN_FIXTURE")
  };WireResponse(200,response.toByteArray(),"text/html; charset=utf-8")
 }
 fun runtime(context:Context,raw:String,port:RequestPort)=AndroidWebBookRuntime(context,raw,port,officialRequests=true){id,broker->FullEngineLoopback(id,broker)}
 fun plugin(context:Context)=ApprovedWebBookPlugin(listOf(WebBookGrant(definition,null,programs.values.map(::digest).toSet(),setOf(digest(library)),engineFactory={raw,port->runtime(context,raw,port)})),network,{wire})
}
