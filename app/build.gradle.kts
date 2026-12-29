plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val appVersion: String = providers.gradleProperty("appVersion").get()
val appVersionCode: Int = appVersion.substringBefore("-").split(".").map { it.toInt() }
    .let { (major, minor, patch) -> major * 1_000_000 + minor * 1_000 + patch }
    .coerceAtLeast(1)

// Upload key for Play, set by the release workflow; local release builds stay unsigned.
val uploadKeystore: String? = System.getenv("ANDROID_KEYSTORE_FILE")

android {
    namespace = "io.solidping.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.solidping.app"
        // 26: notification channels, which the whole alert model rests on.
        minSdk = 26
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
    }

    androidResources {
        // Lists the languages of res/values-* in Android's own settings (App languages, Android 13 and later).
        generateLocaleConfig = true
    }

    buildFeatures {
        buildConfig = true
        compose = true
        viewBinding = true
    }

    signingConfigs {
        if (uploadKeystore != null) {
            create("upload") {
                storeFile = file(uploadKeystore)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (uploadKeystore != null) {
                signingConfig = signingConfigs.getByName("upload")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.appcompat:appcompat:1.8.0")
    implementation("androidx.activity:activity-ktx:1.13.1")
    implementation("androidx.browser:browser:1.10.0")
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("com.google.android.material:material:1.14.0")

    // Web Push on Android. The embedded distributor registers with Google's push service using
    // the SolidPing server's own VAPID key, so there is no Firebase project and no google-services.json.
    implementation("org.unifiedpush.android:connector:3.3.6")
    implementation("org.unifiedpush.android:embedded-fcm-distributor:3.1.0")

    testImplementation("junit:junit:4.13.2")
    // android.jar only has stubs of org.json on the JVM.
    testImplementation("org.json:json:20261213")
}
