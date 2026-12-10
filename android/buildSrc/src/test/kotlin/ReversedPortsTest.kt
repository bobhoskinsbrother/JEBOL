import org.gradle.api.GradleException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class ReversedPortsTest {

    private class Phone(vararg held: String) {
        private val taken = held.toMutableSet()
        val reversed = LinkedHashMap<String, String>()
        private val allowedByAdbServer = HashMap<String, String>()

        fun adb(arguments: List<String>): String = when {
            arguments == listOf("reverse", "--list") ->
                reversed.entries.joinToString("") { "UsbFfs ${it.key} ${it.value}\n" }
            arguments.take(2) == listOf("reverse", "--remove") -> {
                allowedByAdbServer.remove(arguments[2])
                reversed.remove(arguments[2])
                taken.remove(arguments[2])
                ""
            }
            else -> reverse(arguments[1], arguments[2])
        }

        private fun reverse(asked: String, host: String): String {
            allowedByAdbServer[asked] = host
            val bound = if (asked == "tcp:0") "tcp:${50000 + reversed.size}" else asked
            if (bound !in reversed && !taken.add(bound)) {
                throw GradleException("adb: error: cannot bind listener: Address already in use")
            }
            reversed[bound] = host
            return if (asked == "tcp:0") "${bound.removePrefix("tcp:")}\n" else ""
        }

        fun connect(devicePort: String?): String {
            val host = checkNotNull(reversed["tcp:$devicePort"]) { "nothing listens on the phone at $devicePort" }
            check(host in allowedByAdbServer.values) { "adb server aborts: disallowed connect to $host" }
            return host
        }
    }

    private val threeHostPorts =
        mapOf("hostSitePort" to "41135", "hostPlainPort" to "41137", "hostSecurePort" to "41139")

    @Test
    @DisplayName("a port the phone already holds does not stop the host's port being reached")
    fun reachesHostPortThePhoneAlreadyHolds() {
        val phone = Phone("tcp:41137")

        val onPhone = ReversedPorts(phone::adb).reverse(threeHostPorts)

        assertEquals("tcp:41137", phone.connect(onPhone["hostPlainPort"]))
    }

    @Test
    @DisplayName("every host port is reached through the port the tests are given, with the adb server allowing it")
    fun reachesEveryHostPortThroughItsPortOnThePhone() {
        val phone = Phone("tcp:41135", "tcp:41137", "tcp:41139")

        val onPhone = ReversedPorts(phone::adb).reverse(threeHostPorts)

        assertEquals(threeHostPorts.mapValues { "tcp:${it.value}" }, onPhone.mapValues { phone.connect(it.value) })
    }

    @Test
    @DisplayName("a phone whose port is free is given the host's own number")
    fun keepsHostPortNumberWhereThePhoneHasItFree() {
        assertEquals(threeHostPorts, ReversedPorts(Phone()::adb).reverse(threeHostPorts))
    }

    @Test
    @DisplayName("a reversal someone else made is left pointing where it pointed")
    fun leavesAnothersReversalAlone() {
        val phone = Phone()
        phone.adb(listOf("reverse", "tcp:41137", "tcp:8000"))

        val onPhone = ReversedPorts(phone::adb).reverse(threeHostPorts)

        assertEquals("tcp:8000", phone.reversed["tcp:41137"])
        assertEquals("tcp:41137", phone.connect(onPhone["hostPlainPort"]))
    }

    @Test
    @DisplayName("releasing removes the reversals this run made and no other")
    fun releasesOnlyItsOwnReversals() {
        val phone = Phone("tcp:41137")
        phone.adb(listOf("reverse", "tcp:8000", "tcp:8000"))
        val ports = ReversedPorts(phone::adb)
        ports.reverse(threeHostPorts)

        ports.release()

        assertEquals(mapOf("tcp:8000" to "tcp:8000"), phone.reversed)
    }

    @Test
    @DisplayName("a failure that is not about a port being held is reported as it is")
    fun reportsAnyOtherFailure() {
        val unplugged = ReversedPorts { arguments ->
            if (arguments.last() == "--list") "" else throw GradleException("adb: error: device offline")
        }

        val failure = assertThrows(GradleException::class.java) { unplugged.reverse(threeHostPorts) }

        assertEquals("adb: error: device offline", failure.message)
    }
}
