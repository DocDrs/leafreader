package app.leafreader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeAccentTest {
    @Test fun defaultOrInvalidPreferenceKeepsClassicTheme() {
        for (id in listOf(null, "", "unrecognized")) {
            val choice = HomeAccent.fromId(id)
            assertEquals(HomeAccent.CLASSIC, choice)
            assertNull(choice.color(false))
            assertNull(choice.color(true))
        }
    }

    @Test fun explicitChoicesAreStableAndHaveSeparateLightAndDarkAccents() {
        for (choice in HomeAccent.entries.filterNot { it == HomeAccent.CLASSIC }) {
            assertEquals(choice, HomeAccent.fromId(choice.id))
            assertNotEquals(choice.color(false), choice.color(true))
        }
    }
}
