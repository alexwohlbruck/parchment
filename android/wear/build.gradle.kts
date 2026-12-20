plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.parchment.wear"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        // The Data Layer pairs apps by package and signature, so the watch shares the phone's.
        applicationId = "app.parchment"
        minSdk = 34
        targetSdk = 36
        versionCode = 20029000
        versionName = "0.29.0"
        buildConfigField("boolean", "FIXTURES", "false")
        firebaseFields().forEach { (name, value) -> buildConfigField("String", name, "\"$value\"") }
    }

    signingConfigs {
        System.getenv("PARCHMENT_UPLOAD_KEYSTORE")?.let { keystore ->
            create("upload") {
                storeFile = file(keystore)
                storePassword = System.getenv("PARCHMENT_UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PARCHMENT_UPLOAD_KEY_ALIAS")
                keyPassword = System.getenv("PARCHMENT_UPLOAD_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("boolean", "FIXTURES", "true")
        }
        release {
            signingConfig = signingConfigs.findByName("upload")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

tasks.named("preBuild") { dependsOn(":app:exportNativeStrings") }

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.wear.compose.material3)
    implementation(libs.wear.compose.foundation)
    implementation(libs.wear.compose.navigation)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.wear.compose.ui.tooling)

    implementation(libs.play.services.wearable)
    implementation(libs.play.services.location)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.wear.remote.interactions)
    implementation(libs.wear.phone.interactions)
    implementation(libs.wear.ongoing)
    implementation(libs.wear.input)
    implementation(libs.wear.tiles)
    implementation(libs.wear.protolayout)
    implementation(libs.wear.protolayout.expression)
    implementation(libs.wear.protolayout.material3)
    implementation(libs.wear.complications.data.source)
    implementation(libs.glance.wear)
    implementation(libs.remote.creation.compose)
    implementation(libs.remote.material3)
    implementation(libs.androidx.work.runtime)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(testFixtures(project(":core")))
}

/** FCM from the phone app's `google-services.json`: the watch shares its application id. Empty fields turn push off. */
fun firebaseFields(): Map<String, String> {
    val file = rootProject.file("app/google-services.json")
    val empty = mapOf("FCM_PROJECT_ID" to "", "FCM_APP_ID" to "", "FCM_API_KEY" to "", "FCM_SENDER_ID" to "")
    if (!file.exists()) return empty
    @Suppress("UNCHECKED_CAST")
    val json = groovy.json.JsonSlurper().parse(file) as Map<String, Any?>
    val info = json["project_info"] as Map<String, Any?>
    val client = (json["client"] as List<Map<String, Any?>>).firstOrNull() ?: return empty
    val appId = (client["client_info"] as Map<String, Any?>)["mobilesdk_app_id"] as String
    val apiKey = ((client["api_key"] as List<Map<String, Any?>>).first())["current_key"] as String
    return mapOf(
        "FCM_PROJECT_ID" to info["project_id"] as String,
        "FCM_APP_ID" to appId,
        "FCM_API_KEY" to apiKey,
        "FCM_SENDER_ID" to info["project_number"] as String,
    )
}
