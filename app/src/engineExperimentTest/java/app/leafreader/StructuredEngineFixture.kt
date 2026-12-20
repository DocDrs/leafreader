package app.leafreader
import android.content.Context
import app.leafreader.data.*
import app.leafreader.webbook.*
import app.leafreader.webbook.isolated.*
import app.leafreader.offline.ConnectionState
import org.json.*

/** Self-authored multi-stage object/list source. No imported community script or content. */
internal class StructuredEngineFixture(val slot:String="A") {
 val p=ApprovedWebBookPrograms.code
 var offline=false;val requests=java.util.concurrent.CopyOnWriteArrayList<String>()
 val text="自写对象桥接正文，核对多阶段计算、分页与原位置续读。".repeat(90)
 private fun js(k:String)="<js>"+p.getValue(k)+"</js>"
 val rules=JSONObject().put("_engine","official-webbook-experiment-v1").put("bookSourceName","自写对象引擎$slot").put("bookSourceUrl","https://self-fixture.invalid/#object-$slot").put("searchUrl","/search?q={{encodeURIComponent(key)}}&page={{page}}").put("jsLib",ApprovedWebBookPrograms.closureLibrary)
 .put("ruleSearch",JSONObject().put("bookList",js("object-pack-search")+js("object-list-search")).put("name","$.meta.name").put("author","$.meta.author").put("bookUrl","$.link"))
 .put("ruleBookInfo",JSONObject().put("init",js("object-pack-details")+js("object-info-details")).put("tocUrl",js("object-get-toc")))
 .put("ruleToc",JSONObject().put("chapterList","$.groups[*].items[*]"+js("object-list-toc")).put("chapterName","$.meta.title").put("chapterUrl","$.link"))
 .put("ruleContent",JSONObject().put("content",js("object-pack-body")+js("object-render-body")).put("nextContentUrl",js("object-next")))
 val definition get()=LegadoDefinition(ApprovedWebBookPlugin.canonical(rules),true)
 val network=object:ConnectionState{override val online get()=!offline;override val wifi get()=!offline}
 fun response(path:String,query:String?):String=when {
  path=="/search"->JSONObject().put("payload",JSONObject().put("books",JSONArray().put(JSONObject().put("name","对象甲").put("author","自写作者").put("path","/book/a").put("active",true)).put(JSONObject().put("name","对象乙").put("author","自写作者").put("path","/book/b").put("active",true)).put(JSONObject().put("name","忽略").put("path","/book/hidden").put("active",false)))).toString()
  path.startsWith("/book/")->JSONObject().put("catalog",JSONObject().put("path","/toc/"+path.substringAfterLast('/'))).put("tags",JSONArray().put("a").put("b")).toString()
  path.startsWith("/toc/")->{val k=path.substringAfterLast('/');JSONObject().put("groups",JSONArray().put(JSONObject().put("items",JSONArray().put(JSONObject().put("label","第一章").put("path","/c/$k/1")).put(JSONObject().put("label","第二章").put("path","/c/$k/2"))))).toString()}
  path.startsWith("/c/")->{val k=path.split('/')[2];val last=path.endsWith("/2");val second=query=="p=2";val body=if(last)"第二章。$slot"else if(second)"后页。$slot"else text;JSONObject().put("parts",JSONArray().put(JSONObject().put("text",body)).put(JSONObject().put("text",if(second||last)"尾段。"else"首段续行。"))).put("next",if(last)""else if(second)"/c/$k/2"else"?p=2").toString()}
  else->error("NOT_OWN_RESPONSE")
 }
 val wire=WireTransport{u,m,h,b,_->check(!offline);check(m=="GET"&&b==null&&h.keys.none{it.equals("Cookie",true)||it.equals("Authorization",true)});requests+=u.toString();WireResponse(200,response(u.path,u.rawQuery).toByteArray(),"application/json; charset=utf-8")}
 fun runtime(c:Context,raw:String,requests:RequestPort)=AndroidWebBookRuntime(c,raw,requests,officialRequests=true){owner,broker->FullEngineLoopback(owner,broker)}
 fun source(c:android.app.Application)=OfficialWebBookSource(c,definition,network,wire,engineFactory={raw,requests->runtime(c,raw,requests)})
 fun plugin(c:Context)=ApprovedWebBookPlugin(listOf(WebBookGrant(definition,null,p.values.map(::digest).toSet(),setOf(digest(ApprovedWebBookPrograms.closureLibrary)),engineFactory={raw,requests->runtime(c,raw,requests)})),network,{wire})
}
