plugins {
    id("puma.jmh-conventions")
}

dependencies {
    api(project(":puma-model"))
    implementation(libs.slf4j.api)

    testImplementation(testFixtures(project(":puma-model")))
    jmhImplementation(testFixtures(project(":puma-model")))
}
