import net.ltgt.gradle.errorprone.CheckSeverity
import net.ltgt.gradle.errorprone.errorprone

plugins {
    `java-library`
    id("net.ltgt.errorprone")
    id("info.solidsoft.pitest")
}

val libs = the<VersionCatalogsExtension>().named("libs")
fun lib(alias: String) = libs.findLibrary(alias).get()
fun version(alias: String) = libs.findVersion(alias).get().requiredVersion

group = "io.pumatrader"
version = "0.1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

dependencies {
    api(lib("jspecify"))
    errorprone(lib("errorprone-core"))
    errorprone(lib("nullaway"))

    testImplementation(platform(lib("junit-bom")))
    testImplementation(lib("junit-jupiter"))
    testImplementation(lib("jqwik"))
    testImplementation(lib("assertj-core"))
    testRuntimeOnly(lib("junit-platform-launcher"))
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release = 25
    options.compilerArgs.addAll(listOf("-Xlint:all,-processing", "-Werror"))
    options.errorprone {
        check("NullAway", CheckSeverity.ERROR)
        option("NullAway:AnnotatedPackages", "io.pumatrader")
        option("NullAway:JSpecifyMode", "true")
    }
    if (name.contains("test", ignoreCase = true)) {
        options.errorprone.disable("NullAway")
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

pitest {
    pitestVersion = version("pitest")
    junit5PluginVersion = version("pitest-junit5")
    targetClasses = setOf("io.pumatrader.*")
    failWhenNoMutations = false
    timestampedReports = false
}

val checkHeaders = tasks.register<HeaderCheck>("checkHeaders") {
    sources.from(fileTree("src") { include("**/*.java") })
}

tasks.named("check") {
    dependsOn(checkHeaders)
}
