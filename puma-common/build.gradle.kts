plugins {
    id("puma.jmh-conventions")
}

dependencies {
    api(project(":puma-model"))

    testImplementation(testFixtures(project(":puma-model")))
    jmhImplementation(testFixtures(project(":puma-model")))
}
