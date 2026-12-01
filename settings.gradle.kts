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
    }
}
rootProject.name = "PaperChat"
include(":app")
// Call engine (tgcalls + WebRTC, GPLv3 from Telegram X)
include(":calls")
include(":paperkit")
project(":paperkit").projectDir = file("../paperkit/paperkit")
