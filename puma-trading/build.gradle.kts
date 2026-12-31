plugins {
    id("puma.java-conventions")
}

dependencies {
    api(project(":puma-data"))
    api(project(":puma-execution"))
    api(project(":puma-risk"))
    api(project(":puma-portfolio"))

    testImplementation(testFixtures(project(":puma-model")))
}
