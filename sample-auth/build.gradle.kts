import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Pass the Google OAuth *Android* client ID at build time:
//   gradle :sample-auth:assembleDebug -PgoogleClientId=1234-abc.apps.googleusercontent.com
val googleClientId: String = (project.findProperty("googleClientId") as String?)?.trim().orEmpty()
require(googleClientId.isEmpty() || Regex("[A-Za-z0-9._-]+").matches(googleClientId)) {
    "googleClientId contains unexpected characters"
}
val clientIdSuffix = ".apps.googleusercontent.com"
// "1234-abc.apps.googleusercontent.com" -> scheme "com.googleusercontent.apps.1234-abc"
val redirectScheme: String =
    if (googleClientId.endsWith(clientIdSuffix)) {
        "com.googleusercontent.apps." + googleClientId.removeSuffix(clientIdSuffix)
    } else {
        "org.osb.authsample.unconfigured"
    }

android {
    namespace = "org.osb.authsample"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.osb.authsample"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        // AppAuth's RedirectUriReceiverActivity listens on this scheme.
        manifestPlaceholders["appAuthRedirectScheme"] = redirectScheme
        buildConfigField("String", "GOOGLE_CLIENT_ID", "\"$googleClientId\"")
        buildConfigField("String", "REDIRECT_SCHEME", "\"$redirectScheme\"")
    }

    // A fixed debug key (public, for this sample only) keeps the SHA-1 the same on every build,
    // which the Google OAuth Android client needs.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("net.openid:appauth:0.11.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
}
