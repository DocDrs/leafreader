package app.leafreader.data

/** Legado uses a URL fragment as a source identifier; fragments are never HTTP request targets. */
internal object LegadoOrigin {
 fun scope(raw:String):CatalogOrigin {
  val u=try{java.net.URI(raw.trim().substringBefore('#'))}catch(_:Exception){ruleError("bookSourceUrl：地址无效")}
  if(u.rawUserInfo!=null||u.rawQuery!=null||credentialFragment(raw.trim().substringAfter('#',"")))ruleError("bookSourceUrl：不导入凭据或查询参数")
  return CatalogOrigin(raw.trim().substringBefore('#'))
 }
 private fun credentialFragment(raw:String):Boolean {
  var text=raw;repeat(3){if(Regex("(?i)(token|password|cookie|authorization)=").containsMatchIn(text))return true;text=runCatching{java.net.URLDecoder.decode(text,"UTF-8")}.getOrDefault(text)};return false
 }
 fun identity(raw:String,scope:CatalogOrigin):String=if('#' !in raw.trim())scope.root.toString()else raw.trim()
}
