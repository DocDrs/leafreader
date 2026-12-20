"""Executed by the hash-checked generator. Clone pinned parsing, not Android HTTP/file/browser hosts."""
header=source[source.index('class AnalyzeUrl('):source.index('    var ruleUrl')].replace('class AnalyzeUrl(', 'class OfficialAnalyzeUrl(').replace('constructor(mUrl: String)', 'constructor(mUrl: String)')
# Secondary constructor type name is implicit in Kotlin.
props=source[source.index('    var ruleUrl'):source.index('    init {')]
props='\n'.join(x for x in props.splitlines() if 'enabledCookieJar' not in x and 'concurrentRateLimiter' not in x)+'\n'
init=source[source.index('    init {'):source.index('    /**\n     * 访问网站,返回StrResponse')]
# Bound DTO hooks only; original java/source/book objects never enter the interpreter.
init=init.replace('URLEncoder.encode(value, charset)', 'URLEncoder.encode(value, charset.name())')
init=init.replace('bindings["java"] = this','bindings["java"] = this\n            bindings["boundedRuleData"] = ruleData\n            bindings["chapter"] = chapter\n            bindings["requestContext"] = true')
# Selected imports only. These methods are otherwise original, except their class/package names.
imports='''package app.leafreader.fulllegado.model.analyzeRule
import androidx.annotation.Keep
import com.google.gson.annotations.SerializedName
import cn.hutool.core.codec.PercentCodec
import cn.hutool.core.net.RFC3986
import app.leafreader.fullscript.buildScriptBindings
import app.leafreader.fullscript.rhino.*
import app.leafreader.fulllegado.constant.AppPattern
import app.leafreader.fulllegado.data.entities.*
import app.leafreader.fulllegado.help.*
import app.leafreader.fulllegado.help.http.*
import app.leafreader.fulllegado.help.config.AppConfig
import app.leafreader.fulllegado.help.source.*
import app.leafreader.fulllegado.model.*
import app.leafreader.fulllegado.utils.*
import app.leafreader.webbook.*
import java.net.URLEncoder
import java.nio.charset.Charset
import java.util.regex.Pattern
import kotlin.coroutines.*
import kotlin.math.max
'''
option=source[source.index('    @Keep\n    data class UrlOption('):source.index('    data class ConcurrentRecord(')]
firstParty='''
    /** Export data only. Parent policy validates destination, headers, body and all quotas before HTTP. */
    fun describe(): ResolvedRequest {
        require(type==null && !useWebView && webJs==null && proxy==null && dnsIp==null && serverID==null && followRedirects==null && !urlTimeoutConfigured && webViewDelayTime==0L){"UNSUPPORTED_REQUEST_HOST"}
        require(method in setOf(RequestMethod.GET,RequestMethod.POST) && retry in 0..2){"UNSUPPORTED_REQUEST_METHOD"}
        val encoded = if(method==RequestMethod.GET && encodedQuery!=null)urlNoQuery+"?"+encodedQuery else urlNoQuery
        val isForm=method==RequestMethod.POST && (encodedForm!=null || body.isNullOrBlank() || headerMap.entries.any{it.key.equals("Content-Type",true)&&it.value.startsWith("application/x-www-form-urlencoded",true)})
        val payload=if(method==RequestMethod.POST)if(isForm)(encodedForm?:body.orEmpty()) else body else null
        return ResolvedRequest(encoded,method.name,headerMap.toMap(),payload,charset?:"UTF-8",if(isForm)"form"else if(payload!=null)"raw"else"none",retry)
    }
    fun response(response:Reply):String?=if(bodyJs==null)response.body else evalJS(bodyJs!!,response.body)?.toString()
    override fun getSource():BaseSource?=source
    override fun getTag():String?=source?.getTag()
    override fun getBatchContext():BatchContentContext?=null
    override fun ajax(url:Any):String?=error("OPEN_REQUEST_DISABLED")
    override fun log(s:String) {}
    companion object {
        val paramPattern:Pattern=Pattern.compile("\\\\s*,\\\\s*(?=\\\\{)")
        private val pagePattern=Pattern.compile("<(.*?)>")
        private val queryEncoder=RFC3986.UNRESERVED.orNew(PercentCodec.of("!$%&()*+,/:;=?@[\\\\]^`{|}"))
    }
'''
# Copy exact source methods (not entire unsafe transport class) and leave originals in vendor.
path=out/'official-request/OfficialAnalyzeUrl.kt';path.parent.mkdir(parents=True,exist_ok=True)
path.write_text('// Generated from pinned GPL AnalyzeUrl: request parsing and UrlOption retained; bounded host exporter appended.\n'+imports+header+props+init+firstParty+option+'}\n')
