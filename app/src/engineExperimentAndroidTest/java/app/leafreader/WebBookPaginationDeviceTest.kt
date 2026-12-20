package app.leafreader

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.leafreader.data.officialPageable
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebBookPaginationDeviceTest {
    @Test fun nonPagedSearchAndExplicitPageTemplatesWorkWithAndroidRegex() {
        assertFalse(officialPageable("/search/{{key}}"))
        assertFalse(officialPageable("/search?name={{homepage}}"))
        assertTrue(officialPageable("/search?q={{key}}&p={{page}}"))
        assertTrue(officialPageable("/search?q={{key}}&p={{ PAGE + 1 }}"))
        assertTrue(officialPageable("/search?q={{key}}&p=<1,2,3>"))
    }
}
