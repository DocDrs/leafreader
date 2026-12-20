package app.leafreader

import app.leafreader.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class AnonymousRequestPreludeTest {
    private val scope=CatalogOrigin("https://anonymous-fixture.invalid/catalog/")
    private fun plan(prefix:String)=LegadoRequest.plan(prefix+"search?q={{key}}&p={{page-1}}",scope,"中文 + 测试",2)
    @Test fun absentCookieResetIsCompiledWithoutHostsAndPreservesComponentEncoding() {
        for(s in listOf("cookie.removeCookie(source.getKey())","cookie.removeCookie(source.key);","url=source.getKey();cookie.removeCookie(url)","const target=source.key; cookie.removeCookie(target)")) {
            val p=plan("{{ $s }}\n")
            assertEquals("https://anonymous-fixture.invalid/catalog/search?q=%E4%B8%AD%E6%96%87%20%2B%20%E6%B5%8B%E8%AF%95&p=1",p.uri.toString())
            assertEquals("GET",p.method);assertNull(p.body);assertTrue(p.headers.isEmpty())
        }
    }
    @Test fun initializerComposesWithAnonymousPostAndPaging() {
        val p=LegadoRequest.plan("{{url=source.getKey();cookie.removeCookie(url)}}search,{\"method\":\"POST\",\"body\":\"q={{key}}&p={{page}}\"}",scope,"字面+号",3)
        assertEquals("POST",p.method);assertTrue(p.body!!.decodeToString().contains("%2B"));assertTrue(p.body.decodeToString().endsWith("&p=3"))
        assertTrue(LegadoRequest.pageable("{{cookie.removeCookie(source.key)}}search?q={{key}}&p={{page}}"))
    }
    @Test fun initializerCannotTurnIntoAnAccountBridgeNetworkOrScriptCapability() {
        val bad=listOf("cookie.getCookie(source.key)","cookie.removeCookie('https://other.invalid/')","cookie.removeCookie(source.key);java.ajax(source.key)","url=key;cookie.removeCookie(url)","source=source.key;cookie.removeCookie(source)","url=source.key;cookie.removeCookie(url);url", "cookie.removeCookie(source.key);while(true){}","cookie.removeCookie(source.key)||java.ajax(source.key)","x=source.key;x=source.key;cookie.removeCookie(x)","while=source.key;cookie.removeCookie(while)")
        for(s in bad)assertTrue(s,runCatching{plan("{{$s}}")}.isFailure)
    }
    @Test fun resetDoesNotRelaxAuthenticationOrOriginPolicy() {
        for(s in listOf("{{cookie.removeCookie(source.key)}}https://outside.invalid/?q={{key}}","{{cookie.removeCookie(source.key)}}search?password={{key}}","{{cookie.removeCookie(source.key)}}search,{\"method\":\"POST\",\"body\":\"q={{key}}\",\"headers\":{\"Cookie\":\"test\"}}","{{cookie.removeCookie(source.key)}}search?q={{key}},{\"webView\":true}"))assertTrue(runCatching{LegadoRequest.plan(s,scope,"text",1)}.isFailure)
    }
    @Test fun boundedAndNonPrefixInstructionsRemainRejected() {
        for(s in listOf("search?q={{key}}&x={{cookie.removeCookie(source.key)}}","{{cookie.removeCookie(source.key)}}".repeat(3)+"search?q={{key}}","{{cookie.removeCookie(source.key);"+" ".repeat(2048)+"}}search?q={{key}}"))assertTrue(runCatching{LegadoRequest.plan(s,scope,"text",1)}.isFailure)
    }
    @Test fun registryReloadKeepsStrictWholeRowValidationWithAnInjectedReviewer() {
        val app=org.robolectric.RuntimeEnvironment.getApplication()
        val valid=GplRegistryFixture().rules
        val invalid=org.json.JSONObject(valid.toString()).put("loginUrl","/login")
        val mixed=org.json.JSONArray().put(valid).put(invalid).toString()
        val stored=org.json.JSONArray().put(org.json.JSONObject().put("rules",mixed).put("rights",true))
        app.getSharedPreferences("legado-sources-v1",0).edit().putString("items",stored.toString()).commit()
        assertTrue(LegadoSources(app).all().isEmpty())
        assertTrue(LegadoSources(app){s,r->LegadoRules.review(s,r)}.all().isEmpty())
    }
}
