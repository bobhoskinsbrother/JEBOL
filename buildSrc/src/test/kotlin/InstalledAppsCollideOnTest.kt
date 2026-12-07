import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InstalledAppsCollideOnTest {

    @Test
    fun `macOS test classes install the example app into the user's one Applications folder`() {
        assertTrue(installedAppsCollideOn("Mac OS X"))
    }

    @Test
    fun `Linux and Windows end-to-end forks install nothing they share`() {
        assertFalse(installedAppsCollideOn("Linux"))
        assertFalse(installedAppsCollideOn("Windows 11"))
    }
}
