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
rootProject.name = "HAL"
include(":app")

// Lo que comparten las apps (fichero cifrado, tema, la puerta JarvisLink): el repositorio
// droid-common, clonado en la carpeta de al lado. Gradle sustituye `es.altamirano:common` por él.
includeBuild("../droid-common")
