package app.leafreader
import app.leafreader.webbook.isolated.IsolatedEngineService
import app.leafreader.webbook.isolated.IsolationIdentity
import app.leafreader.webbook.isolated.*
import app.leafreader.data.digest
import android.content.*
import android.os.*
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Platform callback behavior is injected; no UID or OS isolation claim. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class OfficialBindingLifecycleTest {
 class Driver:BindingDriver {var binds=0;var unbinds=0;lateinit var c:ServiceConnection;override fun bind(c:ServiceConnection,name:String):Boolean{binds++;this.c=c;return true};override fun unbind(c:ServiceConnection){unbinds++}}
 @Before fun main(){Dispatchers.setMain(UnconfinedTestDispatcher())}
 @After fun done(){Dispatchers.resetMain()}
 private fun transport(d:Driver,timeout:Long=50)=BinderEngineTransport(ApplicationProvider.getApplicationContext(),digest("model-"+token()),CallbackBroker{_,_->error("UNUSED_CALLBACK")},d,timeout)
 @Test fun firstConnectionTimeoutReleasesBindingAndNextAttemptBindsAgain()=runTest {
  val d=Driver();val t=transport(d);assertEquals("CONNECT_TIMEOUT",(runCatching{t.identity()}.exceptionOrNull()as EngineFailure).code);shadowOf(Looper.getMainLooper()).idle();assertEquals(1,d.binds);assertEquals(1,d.unbinds);assertEquals("CONNECT_TIMEOUT",(runCatching{t.identity()}.exceptionOrNull()as EngineFailure).code);shadowOf(Looper.getMainLooper()).idle();assertEquals(2,d.binds);assertEquals(2,d.unbinds);t.close()
 }
 @Test fun temporaryDisconnectKeepsBindingAndWaitsForTheSystemReconnect()=runTest {
  val d=Driver();val t=transport(d,5000);val attempt=async{runCatching{t.identity()}};runCurrent();assertEquals(1,d.binds);d.c.onServiceConnected(ComponentName("self","service"),Messenger(Handler(Looper.getMainLooper()){true}).binder);d.c.onServiceDisconnected(ComponentName("self","service"));assertEquals("ENGINE_DISCONNECTED",(attempt.await().exceptionOrNull()as EngineFailure).code);shadowOf(Looper.getMainLooper()).idle();assertEquals(0,d.unbinds);val retry=async{runCatching{t.identity()}};runCurrent();assertEquals(1,d.binds);assertFalse(retry.isCompleted);t.close();shadowOf(Looper.getMainLooper()).idle();retry.await();assertEquals(1,d.unbinds)
 }
 @Test fun bindingDiedUnbindsBeforeAnExplicitNewBinding()=runTest {
  val d=Driver();val t=transport(d,5000);val attempt=async{runCatching{t.identity()}};runCurrent();d.c.onBindingDied(ComponentName("self","service"));assertEquals("BINDING_DIED",(attempt.await().exceptionOrNull()as EngineFailure).code);shadowOf(Looper.getMainLooper()).idle();assertEquals(1,d.unbinds);val next=async{runCatching{t.identity()}};runCurrent();assertEquals(2,d.binds);t.close();shadowOf(Looper.getMainLooper()).idle();next.await();assertEquals(2,d.unbinds)
 }
 @Test @Config(sdk=[26]) fun api26OrdinaryBindingAndTimeoutCleansUp()=runTest {
  assertTrue(IsolationIdentity.peer(99001,10000))
  val app:android.app.Application=ApplicationProvider.getApplicationContext();val platform=AndroidBindingDriver(app);shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app,IsolatedEngineService::class.java),Binder())
  val connection=object:ServiceConnection {override fun onServiceConnected(n:ComponentName,b:IBinder){};override fun onServiceDisconnected(n:ComponentName){}}
  assertTrue(platform.bind(connection,"ordinary-self-test"));assertTrue(shadowOf(app).boundServiceConnections.contains(connection));platform.unbind(connection);assertTrue(shadowOf(app).unboundServiceConnections.contains(connection))
  val d=Driver();val t=transport(d);assertEquals("CONNECT_TIMEOUT",(runCatching{t.identity()}.exceptionOrNull()as EngineFailure).code);shadowOf(Looper.getMainLooper()).idle();assertEquals(1,d.unbinds);t.close()
 }
}
