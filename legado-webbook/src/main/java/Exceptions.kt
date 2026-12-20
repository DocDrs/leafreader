package app.leafreader.fulllegado.exception
open class NoStackTraceException(s:String):RuntimeException(s)
class ContentEmptyException(s:String):NoStackTraceException(s)
class TocEmptyException(s:String):NoStackTraceException(s)
