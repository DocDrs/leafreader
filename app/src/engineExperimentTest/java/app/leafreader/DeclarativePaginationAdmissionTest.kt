package app.leafreader

import app.leafreader.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=android.app.Application::class)
class DeclarativePaginationAdmissionTest {
    private val raw = """{"bookSourceName":"Pagination fixture","bookSourceUrl":"https://catalog.example.invalid/",
        "searchUrl":"/search?q={{key}}","ruleSearch":{"bookList":".row","name":"a@text","bookUrl":"a@href"},
        "ruleBookInfo":{"tocUrl":"a.toc@href"},
        "ruleToc":{"chapterList":"a.chapter","chapterName":"text","chapterUrl":"href","nextTocUrl":"a.next@href"},
        "ruleContent":{"content":"#body@text","nextContentUrl":"a.next@href"}}"""
    private fun definition(json:JSONObject)=LegadoRules.review(json.toString(),true).accepted.single()
    @Test fun onlyValidatedPaginationFieldsAreRoutable() {
        val base=definition(JSONObject(raw))
        assertTrue(DeclarativeWebBookPreview.eligible(base))
        assertEquals(base.id,LegadoRules.review(base.json,true).accepted.single().id)

        val misfiled=base.config
        misfiled.getJSONObject("ruleSearch").put("nextContentUrl","a.next@href")
        assertFalse(DeclarativeWebBookPreview.eligible(base.copy(json=misfiled.toString())))

        val execution=base.config
        execution.getJSONObject("ruleContent").put("nextContentUrl","@js: 'no script'")
        assertFalse(DeclarativeWebBookPreview.eligible(base.copy(json=execution.toString())))
        assertFalse(DeclarativeWebBookPreview.eligible(base.copy(anonymousSession=true)))
        assertFalse(DeclarativeWebBookPreview.eligible(base.copy(retainedRights=false)))
        val headers=base.config.put("header",JSONObject().put("Accept","text/html"))
        assertFalse(DeclarativeWebBookPreview.eligible(base.copy(json=headers.toString())))
    }
}