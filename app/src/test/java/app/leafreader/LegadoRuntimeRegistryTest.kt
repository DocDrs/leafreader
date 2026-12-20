package app.leafreader
import android.app.Application
import app.leafreader.data.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class) @Config(sdk=[34])
class LegadoRuntimeRegistryTest {
 private fun marker(name:String)=object:LegadoRuntimePlugin{override fun review(input:String,rights:Boolean)=LegadoImportResult(emptyList(),listOf(LegadoRejectedSource(name,"self fixture")));override fun create(app:Application,definition:LegadoDefinition):IndependentBookSource?=null}
 @Test fun outOfOrderClosureCannotRestoreAnAlreadyClosedRuntime(){
  val a=LegadoRuntimeRegistry.install(marker("A"));val b=LegadoRuntimeRegistry.install(marker("B"))
  try{a.close();assertEquals("B",LegadoRuntimeRegistry.review("[]",true).rejected.single().name);b.close();assertEquals(LegadoRules.review("[]",true).rejected,LegadoRuntimeRegistry.review("[]",true).rejected)}finally{a.close();b.close()}
 }
 @Test fun nestedDisableRestoresOnlyAnActiveParentAndThenLegacyReview(){
  val a=LegadoRuntimeRegistry.install(marker("A"));val disabled=LegadoRuntimeRegistry.install(null)
  try{assertEquals(LegadoRules.review("[]",true).rejected,LegadoRuntimeRegistry.review("[]",true).rejected);disabled.close();assertEquals("A",LegadoRuntimeRegistry.review("[]",true).rejected.single().name);a.close();assertEquals(LegadoRules.review("[]",true).rejected,LegadoRuntimeRegistry.review("[]",true).rejected)}finally{disabled.close();a.close()}
 }
}
