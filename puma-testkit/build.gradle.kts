plugins {
    id("puma.java-conventions")
}

dependencies {
    api(project(":puma-common"))

    // The architecture tests see every module, so they can check the layering between them.
    rootProject.subprojects
        .filter { it.name != project.name }
        .forEach { testImplementation(project(":${it.name}")) }
    testImplementation(testFixtures(project(":puma-model")))
    testImplementation(libs.archunit.junit5)
}

// Hundreds of whole sessions for each mutant would take hours, and only mutate the test harness.
pitest {
    excludedTestClasses = setOf("io.pumatrader.testkit.replay.DeterminismReplayTest")
}
