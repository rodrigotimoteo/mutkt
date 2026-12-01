// Like builds whose included build-logic pins plugins to one repository: Gradle then rejects any buildscript
// repository in that build, so the init script must leave included builds alone.
pluginManagement {
    repositories {
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter { includeGroupByRegex("org\\.jetbrains\\.kotlin.*") }
        }
        mavenCentral()
    }
}

rootProject.name = "build-logic"
