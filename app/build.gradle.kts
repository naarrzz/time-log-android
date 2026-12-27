import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The Play Store upload key lives outside the repo: ~/.android/timelog-upload.properties (storeFile, storePassword, keyAlias, keyPassword).
val upload = Properties().apply {
    val f = File(System.getProperty("user.home"), ".android/timelog-upload.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.narzalcaide.timelog"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.narzalcaide.timelog"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.5.2"
    }

    signingConfigs {
        if (upload.isNotEmpty()) create("upload") {
            storeFile = File(upload.getProperty("storeFile"))
            storePassword = upload.getProperty("storePassword")
            keyAlias = upload.getProperty("keyAlias")
            keyPassword = upload.getProperty("keyPassword")
        }
    }

    // site: TimeLog.apk on GitHub Releases. Updates itself; signed with this Mac's debug key like every version so far,
    //       or Android refuses the update.
    // play: the Play Store bundle. No updater and no install permission (Play doesn't allow them); signed with the upload key.
    flavorDimensions += "store"
    productFlavors {
        create("site") {
            dimension = "store"
            signingConfig = signingConfigs.getByName("debug")
            buildConfigField("boolean", "GOOGLE", "true")
        }
        create("play") {
            dimension = "store"
            // Its own ID: it's in the Play link and can never change after the first upload. A different app to Android than the
            // GitHub APK (which Play couldn't update anyway, since the signatures differ), so both fit on one phone while someone
            // without an account moves their logs over.
            applicationId = "com.narzangelo.timelog"
            signingConfig = signingConfigs.findByName("upload")
            // Continue with Google: on once this app ID has its own OAuth client, made with the key Play signs with (GoogleSignIn.kt).
            buildConfigField("boolean", "GOOGLE", "false")
        }
    }

    buildTypes {
        debug {
            // Its own app, on a local test copy of the site with made-up data (README, Testing). Never the real one.
            applicationIdSuffix = ".debug"
            buildConfigField("String", "SITE", "\"http://localhost:8321\"")
            buildConfigField("String", "PAGE", "\"/fake.html\"")
            buildConfigField("String", "TAPS", "\"http://localhost:8321\"")
            buildConfigField("String", "RELEASES", "\"http://localhost:8322\"")
        }
        release {
            buildConfigField("String", "SITE", "\"https://time.narzangelo.com\"")
            buildConfigField("String", "PAGE", "\"/\"")
            buildConfigField("String", "TAPS", "\"https://watch.narzangelo.com\"")
            buildConfigField("String", "RELEASES", "\"https://github.com/naarrzz/time-log-android\"")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation("androidx.activity:activity:1.11.0")
    implementation("androidx.core:core:1.17.0")
    implementation("androidx.webkit:webkit:1.14.0")
    // The app's own screens (screens/): Compose draws them over the page, which stays the engine.
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // Continue with Google
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0") // Android 13 and older
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    constraints { implementation("androidx.fragment:fragment:1.8.9") { because("Google's library asks for 1.0, which breaks the file and permission dialogs") } }
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517") // Android's own JSON classes are empty in unit tests
}
