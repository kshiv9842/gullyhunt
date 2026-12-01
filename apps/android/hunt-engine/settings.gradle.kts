// Standalone build so the engine can be built and tested without the Android SDK:
//   cd apps/android/hunt-engine && ../gradlew test
pluginManagement {
  repositories {
    gradlePluginPortal()
    mavenCentral()
  }
}

dependencyResolutionManagement {
  repositories { mavenCentral() }
}

rootProject.name = "hunt-engine"
