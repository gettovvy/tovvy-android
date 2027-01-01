import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Official builds read a private overlay from ../../android-private (tovvy-core only). Open-source builds don't have it
// and fall back to neutral defaults: they compile and run their tests, but can't talk to Tovvy's server.
val privateDir: File = rootProject.file("../android-private")
val usePrivate = privateDir.isDirectory && !providers.gradleProperty("tovvy.public").isPresent
// Official release signing key: kept OUTSIDE every repo (~/.tovvy-secrets, or TOVVY_KEYSTORE_PROPS). Public builds and
// machines without it fall back to the debug key.
val signingProps = Properties().apply {
    val f = File(System.getenv("TOVVY_KEYSTORE_PROPS") ?: (System.getProperty("user.home") + "/.tovvy-secrets/keystore.properties"))
    if (usePrivate && f.exists()) f.inputStream().use { load(it) }
}
val releaseProps = Properties().apply {
    val f = File(privateDir, "release.properties")
    if (usePrivate && f.exists()) f.inputStream().use { load(it) }
}
fun releaseValue(key: String, env: String, default: String): String =
    releaseProps.getProperty(key) ?: System.getenv(env) ?: default

// Firebase config comes from google-services.json (private overlay, or gitignored app/) at build time. We read it ourselves instead of
// applying the google-services plugin, so the .dev/.play package suffixes build without extra Firebase apps.
val firebase: Map<String, String> = run {
    val f = listOf(File(privateDir, "google-services.json"), file("google-services.json"))
        .firstOrNull { it.exists() && (usePrivate || it.parentFile != privateDir) } ?: file("google-services.json")
    if (!f.exists()) return@run emptyMap()
    @Suppress("UNCHECKED_CAST")
    val root = groovy.json.JsonSlurper().parse(f) as Map<String, Any?>
    val info = root["project_info"] as Map<String, Any?>
    val client = (root["client"] as List<Map<String, Any?>>).first()
    val web = (client["oauth_client"] as List<Map<String, Any?>>).first { it["client_type"] == 3 }
    mapOf(
        "PROJECT_ID" to info["project_id"] as String,
        "PROJECT_NUMBER" to info["project_number"] as String,
        "APP_ID" to (client["client_info"] as Map<String, Any?>)["mobilesdk_app_id"] as String,
        "API_KEY" to ((client["api_key"] as List<Map<String, Any?>>).first()["current_key"] as String),
        "WEB_CLIENT_ID" to web["client_id"] as String,
    )
}

android {
    namespace = "app.tovvy"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.tovvy"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "0.2.4-beta"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        for (k in listOf("PROJECT_ID", "PROJECT_NUMBER", "APP_ID", "API_KEY", "WEB_CLIENT_ID")) {
            buildConfigField("String", "FB_$k", "\"${firebase[k] ?: ""}\"")
        }
    }

    flavorDimensions += "capture"
    productFlavors {
        // ADR-004: sideloaded internal beta reads SMS; Play build is notification-only until SMS exception approval.
        create("beta") {
            dimension = "capture"
            buildConfigField("boolean", "SMS_CAPTURE", "true")
        }
        create("play") {
            dimension = "capture"
            applicationIdSuffix = ".play"
            buildConfigField("boolean", "SMS_CAPTURE", "false")
        }
    }

    signingConfigs {
        if (signingProps.getProperty("storeFile") != null) create("tovvy") {
            storeFile = file(signingProps.getProperty("storeFile"))
            storePassword = signingProps.getProperty("storePassword")
            keyAlias = signingProps.getProperty("keyAlias")
            keyPassword = signingProps.getProperty("keyPassword")
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
            // Emulator -> host machine dev server; dev auth only works against TOVVY_ENV=dev servers.
            buildConfigField("String", "API_BASE", "\"http://10.0.2.2:8800\"")
            buildConfigField("boolean", "DEV_AUTH", "true")
            // ADR-020 QA: email sent with dev tokens ("dev:<uid>|<email>") to test the beta gate; empty = none.
            buildConfigField("String", "DEV_EMAIL", "\"${(System.getenv("TOVVY_DEV_EMAIL") ?: "").filter { it.isLetterOrDigit() || it in "@._+-" }}\"")
            buildConfigField("String", "API_PIN", "\"\"")
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Server URL + certificate pin: private overlay, env (TOVVY_API_BASE / TOVVY_API_PIN), or a neutral default.
            buildConfigField("String", "API_BASE", "\"${releaseValue("api.base", "TOVVY_API_BASE", "https://api.example.invalid")}\"")
            buildConfigField("boolean", "DEV_AUTH", "false")
            buildConfigField("String", "DEV_EMAIL", "\"\"")
            buildConfigField("String", "API_PIN", "\"${releaseValue("api.pin", "TOVVY_API_PIN", "")}\"")
            signingConfig = signingConfigs.findByName("tovvy") ?: signingConfigs.getByName("debug")
        }
    }

    if (usePrivate) sourceSets.getByName("release").res.srcDir(File(privateDir, "res"))

    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}



dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.compose.tooling.preview)
    debugImplementation(libs.compose.tooling)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.messaging)
    implementation(libs.credentials)
    implementation(libs.credentials.play)
    implementation(libs.googleid)
    implementation(libs.play.location)
    testImplementation(libs.junit)
}
