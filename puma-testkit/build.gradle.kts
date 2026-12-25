plugins {
    id("puma.java-conventions")
}

dependencies {
    api(project(":puma-common"))

    // The architecture tests see every module, so they can check the layering between them.
    rootProject.subprojects
        .filter { it.name != project.name }
        .forEach { testImplementation(project(":${it.name}")) }
    testImplementation(libs.archunit.junit5)
}
