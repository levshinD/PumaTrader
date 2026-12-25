plugins {
    id("puma.java-conventions")
}

dependencies {
    api(project(":puma-live"))
    api(project(":puma-adapter-deribit"))
    api(project(":puma-python"))
}
