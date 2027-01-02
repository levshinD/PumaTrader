plugins {
    id("puma.jmh-conventions")
}

dependencies {
    api(project(":puma-trading"))
    implementation(libs.jep)

    testImplementation(testFixtures(project(":puma-model")))
}

// The pumatrader package travels in the jar; Python imports it from there.
sourceSets {
    main {
        resources.srcDir("src/main/python")
    }
    test {
        resources.srcDir("src/test/python")
    }
}

val pythonEnvironment = tasks.register<PythonEnvironment>("pythonEnvironment") {
    group = "build"
    description = "Creates puma-python/.venv, the Python environment that the engine embeds."
    requirements = layout.projectDirectory.file("requirements.txt")
    pythonVersion = "3.13"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    directory = layout.projectDirectory.dir(".venv")
}

val pythonJvmArgs = listOf(
    "--enable-native-access=ALL-UNNAMED",
    "-Dpumatrader.python.environment=${layout.projectDirectory.dir(".venv").asFile.path}",
)

val packagedJar = tasks.named<Jar>("jar").flatMap { it.archiveFile }

tasks.withType<Test>().configureEach {
    dependsOn(pythonEnvironment)
    inputs.file(packagedJar)
    jvmArgs(pythonJvmArgs)
    systemProperty("pumatrader.python.jar", packagedJar.get().asFile.path)
}

// Mutation tests run the same suite, so they need the packaged jar as well.
pitest {
    jvmArgs = packagedJar.map { pythonJvmArgs + "-Dpumatrader.python.jar=${it.asFile.path}" }
}

tasks.named("pitest") {
    dependsOn(pythonEnvironment, tasks.named("jar"))
}

jmh {
    jvmArgs = pythonJvmArgs
}

tasks.named("jmh") {
    dependsOn(pythonEnvironment)
}
