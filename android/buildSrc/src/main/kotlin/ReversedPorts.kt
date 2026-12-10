import org.gradle.api.GradleException

class ReversedPorts(private val adb: (List<String>) -> String) {

    private val onDevice = LinkedHashMap<String, String>()

    fun reverse(hostPorts: Map<String, String>): Map<String, String> {
        val reversedByOthers = standingReversals()
        hostPorts.forEach { (name, hostPort) ->
            val candidates = (listOf(hostPort) + SPARE_DEVICE_PORTS)
                .filterNot { it in onDevice.values || isListed(it, reversedByOthers) }
            onDevice[name] = reverseOnFirstFree(candidates, hostPort)
        }
        return onDevice.toMap()
    }

    fun release() {
        val standing = standingReversals()
        onDevice.values.filter { isListed(it, standing) }
            .forEach { port -> adb(listOf("reverse", "--remove", "tcp:$port")) }
    }

    private fun standingReversals(): String = adb(listOf("reverse", "--list"))

    private fun isListed(devicePort: String, reversals: String): Boolean = reversals.contains(" tcp:$devicePort ")

    private fun reverseOnFirstFree(devicePorts: List<String>, hostPort: String): String {
        var refusal: GradleException? = null
        for (devicePort in devicePorts) {
            try {
                adb(listOf("reverse", "tcp:$devicePort", "tcp:$hostPort"))
                return devicePort
            } catch (failure: GradleException) {
                if (failure.message?.contains(PORT_IS_HELD) != true) {
                    throw failure
                }
                refusal = failure
            }
        }
        throw GradleException("no port on the device was free for the host's $hostPort", refusal)
    }

    private companion object {
        const val PORT_IS_HELD = "Address already in use"
        val SPARE_DEVICE_PORTS = (27100..27119).map(Int::toString)
    }
}
