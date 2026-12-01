import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Pure Kotlin (no Android, no runtime deps): the Hunt Engine.
// Port of packages/hunt-engine (TypeScript). Same seed + same input = same hunt in both.
plugins { kotlin("jvm") version "2.2.10" }

group = "com.gullyhunt"
version = "0.1.0"

java {
  sourceCompatibility = JavaVersion.VERSION_11
  targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
  compilerOptions {
    jvmTarget.set(JvmTarget.JVM_11)
    allWarningsAsErrors.set(true)
  }
}

dependencies { testImplementation(kotlin("test")) }

tasks.test { useJUnitPlatform() }
