package app.leafreader

import androidx.test.core.app.ApplicationProvider
import app.leafreader.data.ReadingStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class ShelfProgressStoreTest {
    private fun store(source:String)=ReadingStore(ApplicationProvider.getApplicationContext<android.app.Application>(),source)
    @Test fun projectionIsAccountScopedAndCannotAlterLegacyBookmarkOrResurrectAfterClear() {
        val a=store("shelf-projection-a")
        val b=store("shelf-projection-b")
        a.save("same","ch-1",15)
        b.save("same","ch-1",15)
        val original=a.position("same")
        assertNull(a.shelfProgress("same"))
        a.recordShelfProgress("same","ch-1",15,null,"开篇",12.5)
        assertEquals(original,a.position("same"))
        assertEquals(12.5,store("shelf-projection-a").shelfProgress("same")!!.percent!!,0.0)
        assertNull(b.shelfProgress("same"))
        a.save("same","ch-2",0,"image")
        assertNull(a.shelfProgress("same"))
        a.recordShelfProgress("same","ch-1",15,null,"旧页",99.0)
        assertNull(a.shelfProgress("same"))
        a.recordShelfProgress("same","ch-2",0,null,"错误图片",90.0)
        assertNull(a.shelfProgress("same"))
        a.recordShelfProgress("same","ch-2",0,"image","第二章",null)
        assertEquals("第二章",a.shelfProgress("same")!!.chapterTitle)
        assertNull(a.shelfProgress("same")!!.percent)
        assertTrue(a.requestCleanup("same"))
        a.recordShelfProgress("same","ch-2",0,"image","迟到页",88.0)
        assertNull(a.position("same"))
        assertNull(a.shelfProgress("same"))
    }
}
