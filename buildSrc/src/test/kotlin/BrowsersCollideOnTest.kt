import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BrowsersCollideOnTest {

    @Test
    fun `macOS coalesces a second Firefox of the same bundle into the first`() {
        assertTrue(browsersCollideOn("Mac OS X"))
    }

    @Test
    fun `Linux and Windows run a browser per fork without collision`() {
        assertFalse(browsersCollideOn("Linux"))
        assertFalse(browsersCollideOn("Windows 11"))
    }
}
