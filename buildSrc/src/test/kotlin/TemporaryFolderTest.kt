import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class TemporaryFolderTest {

    private val checkout = File("/home/someone/JEBOL")
    private val worktree = File("/home/someone/JEBOL/.claude/worktrees/fix")

    @Test
    fun `the same suite in two checkouts keeps its temporary files apart, since each run empties its own folder`() {
        assertNotEquals(
            temporaryFolderFor(checkout, ":devtools:functionalTests"),
            temporaryFolderFor(worktree, ":devtools:functionalTests"),
        )
    }

    @Test
    fun `a suite keeps the same folder from one run to the next, so the next run clears what the last left`() {
        assertEquals(
            temporaryFolderFor(checkout, ":devtools:functionalTests"),
            temporaryFolderFor(File(checkout.path), ":devtools:functionalTests"),
        )
    }

    @Test
    fun `two suites of one checkout keep their temporary files apart`() {
        assertNotEquals(
            temporaryFolderFor(checkout, ":desktop:unitTests"),
            temporaryFolderFor(checkout, ":desktop:functionalTests"),
        )
    }
}
