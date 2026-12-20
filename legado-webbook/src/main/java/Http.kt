package app.leafreader.fulllegado.help.http
object CookieStore
class BackstageWebView(url:String?,html:String,javaScript:String,headerMap:Map<String,String>?,tag:String?,cacheFirst:Boolean,timeout:Int,result:String,isRule:Boolean){init{error("WEBVIEW_DISABLED")};fun getStrResponse()=StrResponse("","")}

class RawResponse(val isRedirect:Boolean=false,val code:Int=200,val priorResponse:RawResponse?=null)
class StrResponse(val url:String,val body:String?,val status:Int=200,redirected:Boolean=false){val raw=RawResponse(priorResponse=if(redirected)RawResponse(true,302)else null);fun code()=status}

enum class RequestMethod { GET,POST,HEAD }
