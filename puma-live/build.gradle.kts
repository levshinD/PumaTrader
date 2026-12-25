plugins {
    id("puma.java-conventions")
}

dependencies {
    api(project(":puma-trading"))
    api(project(":puma-persistence"))
    implementation(libs.disruptor)
}
