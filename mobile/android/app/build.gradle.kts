import java.util.Base64
import java.util.Properties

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

// Release signing for Google Play. android/key.properties (git-ignored) points at the upload keystore:
//   storeFile=D:/keys/drivind-upload.jks
//   storePassword=...
//   keyAlias=upload
//   keyPassword=...
// Without it, release builds fall back to the debug key: fine for test APKs, rejected by Play.
val keyProperties = Properties().apply {
    val f = rootProject.file("key.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasUploadKey = keyProperties.getProperty("storeFile") != null

android {
    namespace = "com.drivind.app"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        // Permanent once published on Google Play: never change it after the first upload.
        applicationId = "com.drivind.app"
        // Firebase Auth needs Android 6.0 (API 23) or newer.
        minSdk = maxOf(flutter.minSdkVersion, 23)
        targetSdk = flutter.targetSdkVersion
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        manifestPlaceholders["usesCleartextTraffic"] = allowHttp.toString()
    }

    signingConfigs {
        if (hasUploadKey) {
            create("upload") {
                storeFile = file(keyProperties.getProperty("storeFile"))
                storePassword = keyProperties.getProperty("storePassword")
                keyAlias = keyProperties.getProperty("keyAlias")
                keyPassword = keyProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName(if (hasUploadKey) "upload" else "debug")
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
