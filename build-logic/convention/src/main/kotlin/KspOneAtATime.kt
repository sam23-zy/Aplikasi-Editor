import org.gradle.api.Project
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

/**
 * Held by every KSP task, and by one at a time. KSP runs inside the Gradle daemon, and two KSP
 * tasks running at once have stalled each other for good: on CI two modules' `kspDebugKotlin`
 * started together and never finished, until the job's time limit. Other tasks still run in
 * parallel with the one KSP task.
 */
abstract class KspLock : BuildService<BuildServiceParameters.None>

/** Applies the lock to this project's KSP tasks (`ksp<Variant>Kotlin`); call where KSP is applied. */
internal fun Project.runKspOneAtATime() {
    val lock = gradle.sharedServices.registerIfAbsent("kspOneAtATime", KspLock::class.java) {
        maxParallelUsages.set(1)
    }
    tasks.named { it.startsWith("ksp") && it.endsWith("Kotlin") }.configureEach {
        usesService(lock)
    }
}
