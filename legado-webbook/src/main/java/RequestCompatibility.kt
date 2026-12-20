package app.leafreader.fulllegado.utils
object EncoderUtils {fun escape(value:String):String=error("ESCAPE_CHARSET_DISABLED")}
fun String.isJsonObject()=trimStart().startsWith('{')
fun String.isJsonArray()=trimStart().startsWith('[')
fun String.isXml()=trimStart().startsWith('<')
