import java.util.Base64

plugins {
    id("com.android.application")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

// Firebase is optional. With android/app/google-services.json (your own Firebase project, git-ignored)
// push notifications work; without it the app still builds and runs, with in-app notifications only.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

// Plain http:// is blocked by Android in release builds. It is allowed only when the app is built
// against an http:// test server (--dart-define=API_BASE_URL=http://192.168.x.x:8081), never for
// an https:// production server. Flutter passes --dart-define values to Gradle base64-encoded.
fun dartDefine(name: String): String = (project.findProperty("dart-defines") as String?)
    ?.split(",")
    ?.map { s: String -> String(Base64.getDecoder().decode(s)) }
    ?.firstOrNull { d: String -> d.startsWith("$name=") }
    ?.substringAfter("=")
    ?: ""
val apiBaseUrl: String = dartDefine("API_BASE_URL")
val allowHttp = apiBaseUrl.isEmpty() || apiBaseUrl.startsWith("http://")

android {
    namespace = "com.carpooling.carpooling_app"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        // TODO: Specify your own unique Application ID (https://developer.android.com/studio/build/application-id.html).
        applicationId = "com.carpooling.carpooling_app"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        // Firebase Auth needs Android 6.0 (API 23) or newer.
        minSdk = maxOf(flutter.minSdkVersion, 23)
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        manifestPlaceholders["usesCleartextTraffic"] = allowHttp.toString()
    }

    buildTypes {
        release {
            // TODO: Add your own signing config for the release build.
            // Signing with the debug keys for now, so `flutter run --release` works.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}
