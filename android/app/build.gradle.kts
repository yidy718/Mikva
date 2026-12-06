import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun propOrEnv(propKey: String, envKey: String): String {
    return (localProps.getProperty(propKey) ?: System.getenv(envKey) ?: "").trim()
}

fun escapeBuildConfig(value: String): String {
    return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}

val supabaseUrl = propOrEnv("supabase.url", "NEXT_PUBLIC_SUPABASE_URL")
val supabaseAnonKey = propOrEnv("supabase.anonKey", "NEXT_PUBLIC_SUPABASE_ANON_KEY")
val mapboxToken = propOrEnv("mapbox.token", "NEXT_PUBLIC_MAPBOX_TOKEN")

android {
    namespace = "dev.yidy.mikva"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "dev.yidy.mikva"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "0.3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "SUPABASE_URL", escapeBuildConfig(supabaseUrl))
        buildConfigField("String", "SUPABASE_ANON_KEY", escapeBuildConfig(supabaseAnonKey))
        // City lookup (/api/towns) lives on our own site; both flavors may reach it (JSON only).
        buildConfigField("String", "MIKVA_SITE_URL", "\"https://mikva.yidy.dev\"")
    }

    // Play upload key (keys/upload.jks, git-ignored). Password: MIKVA_UPLOAD_STORE_PASS in .env
    // or the environment. Used only with `-Pplay`; plain builds stay on the debug key.
    val uploadPass = System.getenv("MIKVA_UPLOAD_STORE_PASS")
        ?: rootProject.file(".env").takeIf { it.exists() }
            ?.readLines()
            ?.firstOrNull { it.startsWith("MIKVA_UPLOAD_STORE_PASS=") }
            ?.substringAfter("=")
            ?.trim()

    signingConfigs {
        create("upload") {
            storeFile = rootProject.file("keys/upload.jks")
            storePassword = uploadPass
            keyAlias = "upload"
            keyPassword = uploadPass
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        // "full" = the regular app on Play: dev.yidy.mikva ("Mikva: Kosher Traveler").
        create("full") {
            dimension = "edition"
            buildConfigField("boolean", "IS_KOSHER_FLAVOR", "false")
            buildConfigField("boolean", "ALLOW_WEBSITE_LINKS", "true")
            buildConfigField("String", "MAPBOX_TOKEN", escapeBuildConfig(mapboxToken))
        }
        // "kosher" = its own Play app, dev.yidy.mikva.kosher, for filtered phones: no browser, photos or web links.
        create("kosher") {
            dimension = "edition"
            applicationIdSuffix = ".kosher"
            versionNameSuffix = "-kosher"
            buildConfigField("boolean", "IS_KOSHER_FLAVOR", "true")
            buildConfigField("boolean", "ALLOW_WEBSITE_LINKS", "false")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (project.hasProperty("play")) "upload" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.car.app)
    implementation(libs.androidx.car.app.projected)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kosherjava.zmanim)

    "fullImplementation"(libs.coil.compose)
    "fullImplementation"(libs.maplibre.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.car.app.testing)
}
