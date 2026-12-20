package app.leafreader.fulllegado.help.coroutine
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import kotlin.coroutines.CoroutineContext
class Coroutine<T>(val result:Deferred<T>){companion object{fun<T>async(scope:CoroutineScope,context:CoroutineContext,start:CoroutineStart=CoroutineStart.DEFAULT,executeContext:CoroutineContext=Dispatchers.Main,semaphore:Semaphore?=null,block:suspend()->T)=Coroutine(scope.async(context,start){if(semaphore==null)block()else semaphore.withPermit{block()}})}}
