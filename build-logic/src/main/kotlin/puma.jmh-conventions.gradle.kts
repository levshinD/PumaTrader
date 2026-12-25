import net.ltgt.gradle.errorprone.errorprone

plugins {
    id("puma.java-conventions")
    id("me.champeau.jmh")
}

val libs = the<VersionCatalogsExtension>().named("libs")

jmh {
    jmhVersion = libs.findVersion("jmh").get().requiredVersion
    // Allocation per operation, for the ADR 0004 acceptance check.
    profilers = listOf("gc")
    resultFormat = "JSON"
    // Run a subset: ./gradlew :puma-core:jmh -Pjmh.includes=fillUpdate
    providers.gradleProperty("jmh.includes").orNull?.let { includes = listOf(it) }
    providers.gradleProperty("jmh.iterations").orNull?.let { iterations = it.toInt() }
    providers.gradleProperty("jmh.forks").orNull?.let { fork = it.toInt() }
}

// JMH's generated benchmark harness is not ours to lint.
tasks.named<JavaCompile>("jmhCompileGeneratedClasses") {
    options.errorprone.enabled = false
    options.compilerArgs.remove("-Werror")
}

// Modules get the plugin before they have benchmarks; JMH fails when it finds none.
tasks.named("jmh") {
    val benchmarks = fileTree("src/jmh") { include("**/*.java") }
    onlyIf("the module has benchmarks") { !benchmarks.isEmpty }
}
