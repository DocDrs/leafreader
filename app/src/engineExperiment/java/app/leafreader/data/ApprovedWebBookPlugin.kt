package app.leafreader.data
import android.app.Application
import app.leafreader.offline.ConnectionState
import app.leafreader.webbook.*
import org.json.*

/** Whole definition grants originate in trusted compiled code, not imported source fields. */
class WebBookGrant(val definition:LegadoDefinition,val scripts:ScriptPort?,val codeHashes:Set<String>,val libraryHashes:Set<String> = emptySet(),val scriptFactory:(()->ScriptPort)?=null,val engineFactory:((String,RequestPort)->WebBookRuntime)?=null)
class ApprovedWebBookPlugin(grants:List<WebBookGrant>,private val network:ConnectionState,private val transport:(LegadoDefinition)->WireTransport):LegadoRuntimePlugin {
 private val byCanonical=grants.associateBy{canonical(JSONObject(it.definition.json))}
 override fun review(input:String,rights:Boolean):LegadoImportResult {
  if(!rights)return LegadoRules.review(input,rights)
  val scan=LegadoCollection.scan(input);val accepted=mutableListOf<LegadoDefinition>();val rejected=mutableListOf<LegadoRejectedSource>()
  for(row in scan.rows){val j=row.json;val own=if(row.damaged||j==null)null else byCanonical[canonical(j)]
   if(own!=null)accepted+=own.definition else if(j!=null&&!row.damaged){val r=LegadoRules.review(j.toString(),rights);accepted+=r.accepted;rejected+=r.rejected}else rejected+=LegadoRejectedSource("来源 ${row.number}","JSON 损坏或编码无效",row.number)
  };return LegadoImportResult(accepted.distinctBy{it.id},rejected,scan.rows.size,scan.recovered)
 }
 override fun create(app:Application,definition:LegadoDefinition):IndependentBookSource? {
  val grant=byCanonical[canonical(definition.config)]?:return null
  require(grant.definition.id==definition.id&&definition.retainedRights)
  return OfficialWebBookSource(app,definition,network,transport(definition),grant.scriptFactory?.invoke()?:grant.scripts,grant.codeHashes,grant.libraryHashes,engineFactory=grant.engineFactory)
 }
 companion object {
  fun canonical(v:Any?):String=when(v){is JSONObject->v.keys().asSequence().toList().sorted().joinToString(",","{","}"){JSONObject.quote(it)+":"+canonical(v.get(it))};is JSONArray->(0 until v.length()).joinToString(",","[","]"){canonical(v.get(it))};is String->JSONObject.quote(v);null,JSONObject.NULL->"null";else->v.toString()}
 }
}
