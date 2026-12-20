package app.leafreader.data
import android.app.Application

/** Optional compiled adapter. Imported JSON cannot install a runtime or grant script capabilities. */
interface LegadoRuntimePlugin {
 fun review(input:String,rights:Boolean):LegadoImportResult
 fun create(app:Application,definition:LegadoDefinition):IndependentBookSource?
}
object LegadoRuntimeRegistry {
 @Volatile private var plugin:LegadoRuntimePlugin?=null
 private val registrations=linkedMapOf<Any,LegadoRuntimePlugin?>()
 /** Trusted application integration only; default is absent in normal builds. */
 @Synchronized fun install(value:LegadoRuntimePlugin?):AutoCloseable {
  val token=Any();registrations[token]=value;plugin=value
  return AutoCloseable{synchronized(this){registrations.remove(token);plugin=registrations.values.lastOrNull()}}
 }
 fun review(input:String,rights:Boolean)=plugin?.review(input,rights)?:LegadoRules.review(input,rights)
 fun create(app:Application,definition:LegadoDefinition):IndependentBookSource=plugin?.create(app,definition)?:LegadoSource(app,definition)
}
