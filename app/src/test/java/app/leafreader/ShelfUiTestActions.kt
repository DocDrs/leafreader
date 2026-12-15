package app.leafreader

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule
import app.leafreader.data.Book

internal fun ComposeTestRule.openShelfDetails(book: Book) =
    onNodeWithTag("shelf-details-${book.key}").performClick()

internal fun ComposeTestRule.openShelfDetails(vm: ReaderViewModel, id: String) =
    openShelfDetails(vm.ui.value.shelfBooks.first { it.id == id })

internal fun ComposeTestRule.startShelfManagement(vm: ReaderViewModel, id: String? = null) =
    startShelfManagement(if (id == null) vm.ui.value.shelfBooks.first() else vm.ui.value.shelfBooks.first { it.id == id })

internal fun ComposeTestRule.startShelfManagement(book: Book) {
    if(onAllNodesWithTag("shelf-manage-exit").fetchSemanticsNodes().isNotEmpty()) {
        onNodeWithTag("shelf-manage-exit").performClick()
    }
    val target=SemanticsMatcher.expectValue(SavedBookIdentity,book.key)
    onNodeWithTag("shelf-list").performScrollToNode(target)
    onNode(target)
        .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnLongClick) { it() }
}
