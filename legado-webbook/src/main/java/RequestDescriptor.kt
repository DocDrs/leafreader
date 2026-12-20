package app.leafreader.webbook
/** Already analyzed by the fixed parser. Parent must validate; it must not re-expand or re-encode this data. */
data class ResolvedRequest(val url:String,val method:String,val headers:Map<String,String>,val body:String?,val charset:String,val bodyKind:String,val retry:Int)
