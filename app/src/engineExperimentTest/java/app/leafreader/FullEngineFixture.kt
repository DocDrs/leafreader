package app.leafreader
import app.leafreader.data.*
import app.leafreader.webbook.*
import app.leafreader.offline.*
import org.json.*
import java.util.concurrent.TimeUnit

/** External child accepts case IDs for these exact self-written programs; no eval-code channel. */
internal class FullEngineScriptPort:ScriptPort {
 var calls=0
 private val portable by lazy{controlledAndroidPort(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>())}
 override fun evaluate(frame:ScriptFrame):ScriptReply {
  if(System.getProperty("lifecycle.classpath").isNullOrBlank()){calls++;return portable.evaluate(frame)}
  val id=FullEnginePrograms.code.entries.singleOrNull{it.value==frame.code}?.key?:error("NOT_SELF_AUTHORED")
  check(frame.library==FullEnginePrograms.library);check(frame.document.length<=524288)
  val initial=JSONTokener(frame.resultJson).nextValue();check(initial is String)
  val states=JSONObject().put("source",JSONObject(frame.sourceState)).put("book",JSONObject(frame.bookState)).put("chapter",JSONObject(frame.chapterState)).put("local",JSONObject(frame.localState))
  val input=JSONObject().put("case",id).put("active",if(frame.title.isNotEmpty())"chapter"else if(frame.name.isNotEmpty())"book"else"search").put("result",initial).put("name",frame.name).put("title",frame.title).put("states",states).put("library",frame.library)
  val proc=ProcessBuilder(System.getProperty("lifecycle.java"),"-Xmx80m","-Xss512k","-XX:+UseSerialGC","-XX:MaxMetaspaceSize=96m","-Djava.security.manager=allow","-cp",System.getProperty("lifecycle.classpath"),"lab.LifecycleWorker").redirectError(ProcessBuilder.Redirect.PIPE).apply{environment().clear();environment()["LANG"]="C.UTF-8";environment()["PATH"]="/usr/bin:/bin"}.start();calls++
  try {
   check(input.toString().length<=786432);proc.outputStream.bufferedWriter().use{it.write(input.toString());it.newLine()}
   val future=java.util.concurrent.CompletableFuture.supplyAsync{proc.inputStream.bufferedReader().use{r->val out=StringBuilder();val b=CharArray(8192);while(true){val n=r.read(b);if(n<0)break;check(out.length+n<=786432);out.append(b,0,n)};out.toString()}}
   val result=JSONObject(future.get(8,TimeUnit.SECONDS));check(proc.waitFor(1,TimeUnit.SECONDS)&&proc.exitValue()==0);check(result.getBoolean("ok")){"WORKER_DENIED"};check(result.getString("programSha256")==digest(frame.code));check(result.getInt("externalRequests")==0)
   fun map(key:String):Map<String,String>{val j=result.getJSONObject("states").getJSONObject(key);return j.keys().asSequence().associateWith{j.getString(it)}}
   val v=result.get("value");val value=if(v is String)JSONObject.quote(v)else v.toString()
   return ScriptReply(value,map("source"),map("book"),map("chapter"),map("local"),frame.sourceId,frame.requestId,digest(frame.code),digest(frame.library.orEmpty()))
  }finally{proc.destroyForcibly()}
 }
}
internal class FullEngineFixture {
 var offline=false;var failBody=false;var failPath:String?=null;var failStatus=500;val requests=mutableListOf<String>();val script=FullEngineScriptPort()
 val text="自写完整引擎正文，验证原生分页、规则状态和离线续读。".repeat(90)
 val rules=JSONObject().put("_engine","official-webbook-experiment-v1").put("bookSourceName","自写完整引擎源").put("bookSourceUrl","https://self-fixture.invalid/").put("searchUrl","/search?q={{key}}&page={{page}}").put("jsLib",FullEnginePrograms.library)
 .put("ruleSearch",JSONObject().put("bookList","@js:"+FullEnginePrograms.code.getValue("search")).put("name","name").put("bookUrl","url"))
 .put("ruleBookInfo",JSONObject().put("init","@js:"+FullEnginePrograms.code.getValue("details")).put("tocUrl","toc"))
 .put("ruleToc",JSONObject().put("chapterList","@js:"+FullEnginePrograms.code.getValue("toc")).put("chapterName","title").put("chapterUrl","url"))
 .put("ruleContent",JSONObject().put("content","@js:"+FullEnginePrograms.code.getValue("content-lib")).put("nextContentUrl","@js:"+FullEnginePrograms.code.getValue("next")))
 val definition get()=LegadoDefinition(ApprovedWebBookPlugin.canonical(rules),true)
 val network=object:ConnectionState{override val online get()=!offline;override val wifi get()=!offline}
 fun reply(path:String,query:String?):String {
  fun body(text:String,part:Int,next:String)=JSONObject().put("body",java.util.Base64.getEncoder().encodeToString(text.toByteArray())).put("part",part).put("next",next).toString()
  return when(path){"/search"->"{\"items\":[{\"name\":\"自写完整引擎书\",\"url\":\"/book/one\"}]}";"/book/one"->"<a class=toc href='/toc'>目录</a><span class=tag>甲</span><span class=tag>乙</span>";"/toc"->"{\"chapters\":[{\"title\":\"第一章\",\"url\":\"/c1\"},{\"title\":\"第二章\",\"url\":\"/c2\"}]}";"/c1"->if(query=="part=2")body("自写第二页。",2,"/c2")else body(text,1,"/c1?part=2");"/c2"->body("自写第二章。",1,"");else->error("NOT_IN_OWN_FIXTURE")}
 }
 val wire=WireTransport{u,m,h,b,_->check(!offline);check(m=="GET"&&b==null&&h.keys.none{it.equals("Authorization",true)||it.equals("Cookie",true)});requests+=u.toString();if((failBody&&u.path=="/c1")||u.path==failPath)WireResponse(failStatus,byteArrayOf(),"application/json")else WireResponse(200,reply(u.path,u.rawQuery).toByteArray(),if(u.path=="/book/one")"text/html"else"application/json")}
 fun plugin()=ApprovedWebBookPlugin(listOf(WebBookGrant(definition,script,FullEnginePrograms.code.values.map(::digest).toSet(),setOf(digest(FullEnginePrograms.library)))),network,{wire})
}

/** Golden file contains self-written data only, produced by the separately pinned official oracle. */
internal fun fullReference():JSONObject {
 val path=System.getProperty("full.reference")
 val bytes=if(!path.isNullOrBlank())java.io.File(path).readBytes()else FullEngineFixture::class.java.classLoader!!.getResourceAsStream("full-webbook-reference.json")!!.use{it.readBytes()}
 check(java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}=="da4ed3628a7eba8c2f5d0cfa0fe6d64df30cf354e8be2718e0f706ccea0a126a")
 return JSONObject(bytes.toString(Charsets.UTF_8)).also{check(it.getBoolean("selfAuthored"))}
}
