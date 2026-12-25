pluginManagement {
    includeBuild("build-logic")
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
    }
}

rootProject.name = "pumatrader"

include(
    "puma-core",
    "puma-model",
    "puma-common",
    "puma-data",
    "puma-execution",
    "puma-risk",
    "puma-portfolio",
    "puma-trading",
    "puma-python",
    "puma-backtest",
    "puma-live",
    "puma-persistence",
    "puma-adapter-deribit",
    "puma-boot",
    "puma-testkit",
)
