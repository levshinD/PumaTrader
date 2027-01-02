import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.SkipWhenEmpty
import org.gradle.api.tasks.TaskAction

/**
 * Fails when a Java or Python source file lacks the LGPL header from docs/headers/. In Python
 * the header's lines start with "#" instead of "//".
 * Ported files (those that say "Derived from NautilusTrader") must also name their Rust
 * source, or for type stubs the upstream stub, at the pinned upstream commit.
 */
abstract class HeaderCheck : DefaultTask() {

    @get:InputFiles
    @get:SkipWhenEmpty
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @TaskAction
    fun check() {
        val problems = sources.files.sorted().mapNotNull { file ->
            val source = file.readText()
            val text = if (file.extension in setOf("py", "pyi")) source.replace(PYTHON_COMMENT, "//") else source
            val lines = text.lineSequence().take(3).toList()
            when {
                lines.getOrNull(0) != RULE ->
                    "${file.path}: first line must be the header rule"
                lines.getOrNull(1)?.startsWith("//  PumaTrader.") != true ->
                    "${file.path}: second line must start with '//  PumaTrader.'"
                LICENSE_LINE !in text ->
                    "${file.path}: missing the LGPL-3.0 license line"
                "Derived from NautilusTrader" in text && !PORTED_FROM.containsMatchIn(text) ->
                    "${file.path}: ported file must say 'Ported from: nautilus_trader/<path> @ $UPSTREAM'"
                else -> null
            }
        }
        if (problems.isNotEmpty()) {
            throw GradleException(
                "License headers missing or wrong (templates in docs/headers/):\n" +
                    problems.joinToString("\n") { "  $it" },
            )
        }
    }

    private companion object {
        val PYTHON_COMMENT = Regex("^#", RegexOption.MULTILINE)
        const val UPSTREAM = "3bc9d273"
        const val RULE =
            "// -------------------------------------------------------------------------------------------------"
        const val LICENSE_LINE =
            "Licensed under the GNU Lesser General Public License Version 3.0"
        val PORTED_FROM = Regex(
            """//  Ported from: nautilus_trader/(crates/\S+\.rs|python/\S+\.pyi) @ $UPSTREAM""")
    }
}
