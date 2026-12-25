plugins {
    id("puma.java-conventions")
    id("me.champeau.jmh")
}

val libs = the<VersionCatalogsExtension>().named("libs")

jmh {
    jmhVersion = libs.findVersion("jmh").get().requiredVersion
}
