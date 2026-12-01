import java.util.Properties
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
  alias(libs.plugins.firebase.crashlytics)
}

// Local secrets from apps/android/.env (gitignored). Read here rather than by the secrets
// plugin so an empty value still gives valid Java ("").
val env = Properties().apply {
  val f = rootProject.file(".env")
  if (f.exists()) f.inputStream().use { load(it) }
}
fun envString(key: String) = "\"" + env.getProperty(key, "").trim().replace("\\", "").replace("\"", "") + "\""

android {
  namespace = "com.gullyhunt.app"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.gullyhunt.app"
    minSdk = 24
    targetSdk = 36
    versionCode = 6
    versionName = "1.0.5"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Google Maps Platform key: Maps SDK (manifest) + Places API (New). Restrict it in Cloud
    // Console to this package + signing SHA-1; Android keys are meant to ship in the APK.
    val mapsKey = env.getProperty("GOOGLE_MAPS_API_KEY", "").trim()
    manifestPlaceholders["MAPS_API_KEY"] = mapsKey
    buildConfigField("String", "GOOGLE_MAPS_API_KEY", envString("GOOGLE_MAPS_API_KEY"))
    // Public pages (Play policy): privacy policy and the web form to delete an account.
    buildConfigField("String", "PRIVACY_POLICY_URL", envString("PRIVACY_POLICY_URL"))
    buildConfigField("String", "ACCOUNT_DELETE_URL", envString("ACCOUNT_DELETE_URL"))
    // Mappls OAuth client id (public). The client secret never ships in the APK (MapplsClient).
    buildConfigField("String", "MAPPLS_CLIENT_ID", envString("MAPPLS_CLIENT_ID"))
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      buildConfigField("boolean", "CURFEW_ENABLED", "true")
      // Owner, 29 Nov 2026: players can open every stop of their hunt (no getting stuck on one).
      buildConfigField("boolean", "UNLOCK_ALL_STOPS", "true")
      // Our AI server (owner, 24 Nov 2026): no AI key in any APK; requests carry Firebase tokens.
      buildConfigField("String", "AI_GATEWAY_URL", envString("AI_GATEWAY_URL"))
      isCrunchPngs = false
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // No secrets in any APK: App Check uses a per-phone debug secret (see AppCheckConfig),
      // and the AI keys live on our AI server (apps/backend/src/llm-gateway).
      // TEMPORARY (owner, 17 Nov 2026): testers may play at any hour. Release is always "true".
      buildConfigField("boolean", "CURFEW_ENABLED", "false")
      // Every stop open, same as release (owner, 29 Nov 2026).
      buildConfigField("boolean", "UNLOCK_ALL_STOPS", "true")
      // Our AI server's address (not a secret; requests carry the player's Firebase tokens).
      buildConfigField("String", "AI_GATEWAY_URL", envString("AI_GATEWAY_URL"))
      // Test APKs go to real phones only: skip the emulator (x86) copies of the ML Kit native
      // libraries (~42 MB). Run with -PwithX86 to keep them for an x86 emulator.
      if (!project.hasProperty("withX86")) {
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
      }
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  ignoreList.add("MAPPLS_CLIENT_ID")
  ignoreList.add("MAPPLS_CLIENT_SECRET")
  ignoreList.add("GOOGLE_MAPS_API_KEY")
  // Keep every .env key here: the plugin would otherwise copy it into the APK.
  ignoreList.add("GEMINI_API_KEY")
  ignoreList.add("AI_GATEWAY_URL")
  ignoreList.add("FREELLM_BASE_URL")
  ignoreList.add("FREELLM_API_KEY")
  ignoreList.add("FREELLM_PHOTOS")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation("com.gullyhunt:hunt-engine")
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  // Crash reports (no user id, no personal data; owner, 2 Dec 2026).
  implementation("com.google.firebase:firebase-crashlytics")
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // App Check: Play Integrity in release; the debug provider never ships in a release APK.
  implementation("com.google.firebase:firebase-appcheck")
  releaseImplementation(libs.firebase.appcheck.playintegrity)
  debugImplementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // Play Store: update check (owner, 1 Dec 2026) and the review card after good feedback.
  implementation(libs.play.app.update)
  implementation(libs.play.review)
  // On-device face detection: faces are pixelated before a photo goes to the public feed.
  implementation("com.google.mlkit:face-detection:16.1.7")
  // On-device image labels: first layer of the photo check (offline, free).
  implementation("com.google.mlkit:image-labeling:17.0.9")
  implementation(libs.play.services.location)
  implementation(libs.play.services.maps)
  implementation(libs.maps.compose)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}
