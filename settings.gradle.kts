pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Only for the engine's FreeReflection dependency, so nothing else can be pulled from here.
        maven("https://jitpack.io") {
            content { includeGroup("com.github.tiann") }
        }
    }
}
rootProject.name = "TinyBox"
include(":app")
// Sandbox engine: vendored NewBlackbox (see ENGINE.md) and the two modules it builds with.
include(":Bcore")
include(":black-reflection")
include(":compiler")
