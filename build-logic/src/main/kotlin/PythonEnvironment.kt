import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Nested
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.jvm.toolchain.JavaLauncher
import org.gradle.process.ExecOperations

/**
 * Creates the Python environment that the engine embeds, with uv, from a lock file with hashes.
 * Jep is built from source against the toolchain's JDK, so this needs a C compiler. The output is
 * a marker file: Python may write caches into the environment without making it out of date.
 */
abstract class PythonEnvironment @Inject constructor(private val execs: ExecOperations) :
    DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val requirements: RegularFileProperty

    @get:Input
    abstract val pythonVersion: Property<String>

    @get:Nested
    abstract val javaLauncher: Property<JavaLauncher>

    @get:Internal
    abstract val directory: DirectoryProperty

    @get:OutputFile
    val marker: Provider<RegularFile>
        get() = directory.file(".puma-environment")

    @TaskAction
    fun create() {
        val environment = directory.get().asFile
        uv("venv", "--quiet", "--clear", "--python", pythonVersion.get(), environment.path)
        uv(
            "pip", "install", "--quiet", "--python", environment.path, "--require-hashes",
            "--build-constraints", requirements.get().asFile.path,
            "--compile-bytecode", "--requirements", requirements.get().asFile.path,
        )
        marker.get().asFile.writeText("Created by ./gradlew :puma-python:pythonEnvironment\n")
    }

    private fun uv(vararg arguments: String) {
        try {
            execs.exec {
                commandLine(listOf("uv") + arguments)
                environment("JAVA_HOME", javaLauncher.get().metadata.installationPath.asFile.path)
            }
        } catch (e: Exception) {
            throw GradleException(
                "Could not create the Python environment. This needs uv (https://docs.astral.sh/uv/), " +
                    "Python ${pythonVersion.get()} and a C compiler, all on the PATH that Gradle " +
                    "was started with. See docs/specs/python-host.md.",
                e,
            )
        }
    }
}
