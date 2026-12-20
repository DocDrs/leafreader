#!/usr/bin/env python3
"""Hash-check pinned originals; generate namespace-only experimental copies. Never execute source rules."""
from pathlib import Path
import json,hashlib,sys,shutil
module=Path(sys.argv[1]);out=Path(sys.argv[2]);manifest=json.loads((module/'provenance.json').read_text())
if out.exists():shutil.rmtree(out)
for row in manifest['files']:
 p=module/row['file'];b=p.read_bytes();assert hashlib.sha256(b).hexdigest()==row['sha256']
 if not row['compile']:continue
 if p.name=='BaseSource.kt':
  method=b.decode().split('    fun getHeaderMap(hasLoginHeader: Boolean = false)')[1].split('    /**\n     * 获取用于登录的头部信息')[0]
  target=out/'official-request/PinnedAnonymousSourceHeaders.kt';target.parent.mkdir(parents=True,exist_ok=True)
  preamble='''package app.leafreader.webbook
import app.leafreader.fulllegado.utils.GSON
import app.leafreader.fulllegado.utils.fromJsonObject
/** Pinned GPL getHeaderMap body; callable only after the independent anonymous policy preflight. */
class PinnedAnonymousSourceHeaders(private val header:String?,defaultUa:String){
 private object AppConst {const val UA_NAME="User-Agent"}
 private val AppConfig=object{val userAgent=defaultUa}
 private object AppLog {fun put(s:String,e:Exception){}}
 private object JsSourceEngine {fun normalizeJsResult(value:Any?):String=error("HEADER_SCRIPT_DISABLED")}
 private fun extractInlineJs(raw:String):String? {require(!Regex("(?i)@js|<js").containsMatchIn(raw)){"HEADER_SCRIPT_DISABLED"};return null}
 private fun evalJS(code:String):Any?=error("HEADER_SCRIPT_DISABLED")
 private fun getLoginHeaderMap():Map<String,String>?=error("LOGIN_HEADERS_DISABLED")
 private fun Map<String,String>.has(key:String,ignoreCase:Boolean)=keys.any{it.equals(key,ignoreCase)}
'''
  target.write_text(preamble+'    fun getHeaderMap(hasLoginHeader: Boolean = false)'+method+'}\n')
  continue
 if p.name=='AnalyzeUrlNetworkOptions.kt':
  section=b.decode().split('internal fun parseRequestTimeoutMillis')[1].split('internal fun parseDnsIpAddresses')[0]
  target=out/'official-request/RequestOptionParsing.kt';target.parent.mkdir(parents=True,exist_ok=True)
  target.write_text('package app.leafreader.fulllegado.model.analyzeRule\nprivate val MAX_OKHTTP_TIMEOUT_MILLIS=Int.MAX_VALUE.toLong()\ninternal fun parseRequestTimeoutMillis'+section)
  continue
 if p.name=='NetworkUtils.kt':
  section=b.decode().split('    private val notNeedEncodingQuery:')[1].split('    /**\n     * 获取绝对地址')[0]
  target=out/'official-request/PinnedRequestEncoding.kt';target.parent.mkdir(parents=True,exist_ok=True)
  target.write_text('package app.leafreader.fulllegado.utils\nimport java.util.BitSet\nobject PinnedRequestEncoding {\n    private val notNeedEncodingQuery:'+section+'}\n')
  continue
 if p.name=='ScriptBindings.kt':
  shared=b.decode().replace('package com.script','package app.leafreader.webbook.shared').replace('import com.script.rhino.RhinoScriptEngine','import app.leafreader.webbook.shared.RhinoScriptEngine').replace('Context.javaToJS(value, this)','PlainBinding.wrap(value)').replace('cx.initStandardObjects()','cx.initSafeStandardObjects(null,true)').replace('import org.htmlunit.corejs.javascript.ConcurrentNativeObject','').replace('ConcurrentNativeObject()', 'NativeObject()')
  shared=shared.replace('        private val sharedGlobalLock = Any()', '        @JvmStatic fun discardBoundedState(key:String) { synchronized(sharedGlobalLock) { sharedGlobals.remove(key); sharedGlobalGenerations.remove(key) } }\n        private val sharedGlobalLock = Any()')
  target=out/'shared/ScriptBindings.kt';target.parent.mkdir(parents=True,exist_ok=True);target.write_text('// Pinned GPL binding clone; only plain/Scriptable bindings and safe standard globals.\n'+shared)
  continue
 if p.name=='AnalyzeUrl.kt':
  from pathlib import Path
  exec((module.parent/'tools/generate_analyze_url_core.py').read_text(),{'module':module,'out':out,'source':b.decode()})
  continue
 f=out/p.relative_to(module/'vendor');f.parent.mkdir(parents=True,exist_ok=True)
 s=b.decode().replace('io.legado.app','app.leafreader.fulllegado').replace('com.script','app.leafreader.fullscript').replace('splitties.init','app.leafreader.fullinit').replace('org.jsoup','app.leafreader.legadoshadow.jsoup')
 if p.name=='AnalyzeRule.kt':
  marker='bindings["java"] = this';assert s.count(marker)==1;s=s.replace(marker,marker+'\n            bindings["boundedRuleData"] = ruleData')
 f.write_text('// Generated namespace adaptation; AnalyzeRule additionally exposes ruleData only to the DTO serializer. Original GPL source remains in vendor.\n'+s)
print('Verified fixed WebBook originals; generated private namespaces')
