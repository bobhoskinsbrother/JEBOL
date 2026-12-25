import com.sun.management.OperatingSystemMXBean
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.testing.Test
import org.gradle.build.event.BuildEventsListenerRegistry
import org.gradle.internal.Factory
import org.gradle.internal.work.WorkerLeaseService
import org.gradle.tooling.events.FinishEvent
import org.gradle.tooling.events.OperationCompletionListener
import org.gradle.tooling.events.task.TaskOperationDescriptor
import java.io.File
import java.lang.management.ManagementFactory
import javax.inject.Inject

private const val MEBIBYTE = 1024L * 1024

private const val GIBIBYTE = 1024 * MEBIBYTE

const val MEMORY_AN_END_TO_END_FORK_NEEDS = 4 * GIBIBYTE

private const val GRADLES_DEFAULT_TEST_HEAP = 512 * MEBIBYTE

private const val MEMORY_A_FORK_NEEDS_BEYOND_ITS_HEAP = 512 * MEBIBYTE

private const val MEMORY_KEPT_FOR_THE_BUILD_ITSELF = 2 * GIBIBYTE

private const val TEST_CLASSES_A_FORK_IS_WORTH = 8

private const val MEMORY_RECHECK_MILLIS = 10_000L

abstract class TestForkMemory : BuildService<BuildServiceParameters.None>, OperationCompletionListener {

    private val claims = ForkClaims()

    fun claimForks(request: ForkRequest, workerSlots: WorkerSlots): Int =
        grantNow(request) ?: workerSlots.whileNotHoldingOne { awaitGrant(request) }

    @Synchronized
    private fun grantNow(request: ForkRequest): Int? = claims.grant(request, ::readBudget)

    @Synchronized
    private fun awaitGrant(request: ForkRequest): Int {
        try {
            while (true) {
                claims.grant(request, ::readBudget)?.let { return it }
                (this as Object).wait(MEMORY_RECHECK_MILLIS)
            }
        } finally {
            claims.forget(request.taskPath)
            (this as Object).notifyAll()
        }
    }

    private fun readBudget(): Long =
        (readAvailableMemory() ?: readTotalMemory()) - MEMORY_KEPT_FOR_THE_BUILD_ITSELF

    @Synchronized
    override fun onFinish(event: FinishEvent) {
        val finished = event.descriptor as? TaskOperationDescriptor ?: return
        if (claims.release(finished.taskPath)) {
            (this as Object).notifyAll()
        }
    }
}

abstract class WorkerSlots @Inject constructor(private val leases: WorkerLeaseService) {

    fun <T> whileNotHoldingOne(wait: () -> T): T =
        leases.withoutLocks(listOf(leases.currentWorkerLease), Factory { wait() })!!
}

interface BuildEvents {
    @get:Inject
    val registry: BuildEventsListenerRegistry
}

private fun Project.testForkMemory(): Provider<TestForkMemory> {
    val memory = gradle.sharedServices.registerIfAbsent("testForkMemory", TestForkMemory::class.java) {}
    objects.newInstance(BuildEvents::class.java).registry.onTaskCompletion(memory)
    return memory
}

fun Test.takesForksFromMemoryLeft(memoryEachForkNeeds: Long? = null, fewestForks: Int = 1) {
    val memory = project.testForkMemory()
    usesService(memory)
    val taskPath = path
    val workerSlots = project.objects.newInstance(WorkerSlots::class.java)
    doFirst {
        val test = this as Test
        val need = memoryEachForkNeeds ?: (heapBytes(test.maxHeapSize) + MEMORY_A_FORK_NEEDS_BEYOND_ITS_HEAP)
        val mostForks = minOf(test.maxParallelForks, forksItsClassesCanUse(test))
        test.maxParallelForks = memory.get().claimForks(
            ForkRequest(taskPath, need, mostForks, fewestForks), workerSlots)
        test.logger.lifecycle("{} runs in {} forks of {} MB", taskPath, test.maxParallelForks, need / MEBIBYTE)
    }
}

private fun forksItsClassesCanUse(test: Test): Int {
    val classes = test.candidateClassFiles.files.count { !it.name.contains('$') }
    return maxOf(1, (classes + TEST_CLASSES_A_FORK_IS_WORTH - 1) / TEST_CLASSES_A_FORK_IS_WORTH)
}

private fun heapBytes(written: String?): Long {
    if (written.isNullOrBlank()) {
        return GRADLES_DEFAULT_TEST_HEAP
    }
    val amount = written.dropLast(1).toLong()
    return when (written.last().lowercaseChar()) {
        'g' -> amount * GIBIBYTE
        'm' -> amount * MEBIBYTE
        'k' -> amount * 1024
        else -> written.toLong()
    }
}

private fun readTotalMemory(): Long =
    (ManagementFactory.getOperatingSystemMXBean() as OperatingSystemMXBean).totalMemorySize

private fun readAvailableMemory(): Long? {
    val meminfo = File("/proc/meminfo")
    if (!meminfo.isFile) {
        return null
    }
    return meminfo.readLines()
        .firstOrNull { it.startsWith("MemAvailable:") }
        ?.split(Regex("\\s+"))
        ?.getOrNull(1)
        ?.toLongOrNull()
        ?.times(1024)
}
