import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WebSetupTest {

    private val jvm = """
        name: postgres
        setups: [
            jvm [
                provider: org.example.OnTheJvm
                needs: [%web.jar]
            ]
        ]
        """.trimIndent()

    @Test
    fun `a jar with a jvm setup alone is refused by name`() {
        assertEquals(
            "jebol-postgres.jar has no web setup in META-INF/jebol/extension.reb, so a site cannot carry it",
            whyNoSiteCanCarry("jebol-postgres.jar", jvm),
        )
    }

    @Test
    fun `a jar with no descriptor is refused`() {
        assertEquals(
            "other.jar has no web setup in META-INF/jebol/extension.reb, so a site cannot carry it",
            whyNoSiteCanCarry("other.jar", ""),
        )
    }

    @Test
    fun `a jar with a web setup is carried`() {
        assertNull(whyNoSiteCanCarry("jebol-sqlite.jar", "$jvm\n    web [\n        assets: []\n    ]\n"))
    }
}
