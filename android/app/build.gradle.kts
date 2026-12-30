import java.io.OutputStream
import javax.inject.Inject
import org.gradle.process.ExecOperations
import org.gradle.work.DisableCachingByDefault

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/** Ressel, the private 3D engine: release bundles require a separate explicit opt-in. */
val resselLibrary = providers.gradleProperty("parchment.ressel").orNull?.let(::file)
val resselRelease = providers.gradleProperty("parchment.resselRelease").orNull == "true"
if (resselRelease) require(resselLibrary?.isFile == true) { "Ressel release requires a local AAR" }
val RESSEL_BUILD_TYPES = if (resselRelease) listOf("debug", "profile", "release") else listOf("debug", "profile")

android {
    namespace = "app.parchment"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.parchment"
        minSdk = 31
        targetSdk = 36
        versionCode = 10031061
        versionName = "0.31.6-1"
        buildConfigField("boolean", "LAUNCH_OPTIONS", "false")
        firebaseFields().forEach { (name, value) -> buildConfigField("String", name, "\"$value\"") }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // The Play upload key, from the release workflow; without it bundleRelease writes an unsigned bundle.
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
            buildConfigField("boolean", "LAUNCH_OPTIONS", "true")
            ndk { abiFilters += "arm64-v8a" }
        }
        release {
            signingConfig = signingConfigs.findByName("upload")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        create("profile") {
            initWith(getByName("release"))
            applicationIdSuffix = providers.gradleProperty("parchment.profileSuffix").getOrElse(".profile")
            buildConfigField("boolean", "LAUNCH_OPTIONS", "true")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            ndk { abiFilters += "arm64-v8a" }
        }
        // Debug for the Android Automotive emulator, which runs the car screens without Android Auto or a phone.
        create("car") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".car"
            matchingFallbacks += "debug"
        }
    }

    // Profile builds ship like release, so they take release's stand-ins for debug-only screens.
    sourceSets.getByName("profile").kotlin.srcDir("src/release/java")
    sourceSets.getByName("car") {
        kotlin.srcDir("src/debug/java")
        res.srcDir("src/debug/res")
        assets.srcDir("src/debug/assets")
    }

    // The code that draws with Ressel, or its stand-in.
    listOf("debug", "profile", "release", "car").forEach { type ->
        val carried = resselLibrary != null && type in RESSEL_BUILD_TYPES
        if (carried) sourceSets.getByName(type).kotlin.srcDir("../ressel/java")
        sourceSets.getByName(type).kotlin.srcDir(if (carried) "src/ressel/java" else "src/withoutRessel/java")
    }
    if (resselLibrary != null) sourceSets.getByName("testDebug").kotlin.srcDir("src/testRessel/java")

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Read with ranges by the bundled-asset interceptor, which needs a seekable file.
        noCompress += "pmtiles"
    }

    testOptions {
        // Robolectric runs the Room and storage tests on the JVM.
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.compose.material3.adaptive.layout)
    implementation(libs.compose.material3.adaptive.navigation)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.maplibre)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)
    implementation(libs.androidx.browser)
    implementation(libs.openlocationcode)
    implementation(libs.jts.core)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.zxing.core)
    implementation(libs.play.services.code.scanner)
    implementation(libs.play.services.location)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.appsearch)
    implementation(libs.androidx.appsearch.platform.storage)
    implementation(libs.androidx.car.app)
    implementation(libs.androidx.car.app.projected)
    "carImplementation"(libs.androidx.car.app.automotive)
    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)

    resselLibrary?.let { library -> RESSEL_BUILD_TYPES.forEach { add("${it}Implementation", files(library)) } }

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.room.testing)
    testImplementation(libs.robolectric)
    testImplementation(testFixtures(project(":core")))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.accessibility.test.framework)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.guava.android)
    debugImplementation(libs.compose.ui.test.manifest)
}

/** Runs the web's `bun run export:styles` when its inputs change; see docs/native/features/03-basemap.md. */
@DisableCachingByDefault(because = "Writes into the web package")
abstract class ExportMapStyles @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal abstract val webDir: DirectoryProperty

    @get:OutputDirectory abstract val stylesDir: DirectoryProperty

    @TaskAction
    fun export() {
        exec.exec {
            workingDir = webDir.get().asFile
            commandLine(Bun.executable(), "run", "export:styles")
            standardOutput = OutputStream.nullOutputStream()
        }
    }
}

/** Writes the generated string resources from the web's i18n JSON when it changes; see docs/native/features/00b-i18n.md. */
@DisableCachingByDefault(because = "Writes into the source tree")
abstract class ExportNativeStrings @Inject constructor(private val exec: ExecOperations) : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal abstract val repoDir: DirectoryProperty

    @get:OutputFiles abstract val resources: ConfigurableFileCollection

    @TaskAction
    fun export() {
        exec.exec {
            workingDir = repoDir.get().asFile
            commandLine(Bun.executable(), "scripts/export-native-strings.ts", "--platform", "android")
            standardOutput = OutputStream.nullOutputStream()
        }
    }
}

object Bun {
    fun executable(): String =
        listOf("/usr/local/bin/bun", "/opt/homebrew/bin/bun", "${System.getProperty("user.home")}/.bun/bin/bun")
            .firstOrNull { File(it).canExecute() } ?: "bun"
}

/** Copies the export, plus the Latin glyphs and globe relief its styles name, into the APK under `web/`. */
@DisableCachingByDefault(because = "A plain copy")
abstract class BundleMapStyles @Inject constructor(private val fs: FileSystemOperations) : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val stylesDir: DirectoryProperty

    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val fontsDir: DirectoryProperty

    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val reliefDir: DirectoryProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    /** Latin and Latin Extended; every other glyph range loads from the network. */
    private val glyphRanges = listOf("0-255.pbf", "256-511.pbf")

    @TaskAction
    fun bundle() {
        val styles = stylesDir.get().asFile.listFiles { f -> f.extension == "json" }.orEmpty().map { it.readText() }
        val fonts = fontsDir.get().asFile.listFiles().orEmpty().filter { font -> styles.any { "\"${font.name}\"" in it } }
        fs.sync {
            into(outputDir)
            from(stylesDir) { into("web/styles/v1") }
            from(reliefDir) { into("web/globe/v2/relief") }
            fonts.forEach { font -> from(font) { include(glyphRanges); into("web/fonts/${font.name}") } }
        }
    }
}

val web = rootProject.layout.projectDirectory.dir("../web")
val exportMapStyles = tasks.register<ExportMapStyles>("exportMapStyles") {
    webDir.set(web)
    stylesDir.set(web.dir("public/styles/v1"))
    sources.from(
        web.file("scripts/export-map-styles.ts"),
        web.dir("scripts/lib"),
        web.dir("src/lib"),
        web.dir("src/types"),
        web.dir("public/sprites"),
        web.dir("public/icons"),
        web.dir("public/globe/v2/vector"),
        web.file("bun.lock"),
        rootProject.layout.projectDirectory.dir("../server/src/lib"),
    )
}
val bundleMapStyles = tasks.register<BundleMapStyles>("bundleMapStyles") {
    stylesDir.set(exportMapStyles.flatMap { it.stylesDir })
    fontsDir.set(web.dir("public/fonts"))
    reliefDir.set(web.dir("public/globe/v2/relief"))
    outputDir.set(layout.buildDirectory.dir("generated/basemap"))
}

val repo = rootProject.layout.projectDirectory.dir("..")
val exportNativeStrings = tasks.register<ExportNativeStrings>("exportNativeStrings") {
    repoDir.set(repo)
    sources.from(web.dir("src/lib/i18n"), repo.file("scripts/export-native-strings.ts"))
    resources.from(
        layout.projectDirectory.file("src/main/res/values/strings.xml"),
        layout.projectDirectory.file("src/main/res/values-es/strings.xml"),
        layout.projectDirectory.file("src/main/res/xml/locales_config.xml"),
    )
}
tasks.named("preBuild") { dependsOn(exportNativeStrings) }
val checkNativeStrings = tasks.register<Exec>("checkNativeStrings") {
    description = "Fails when the string resources differ from a fresh export or UI code hard-codes text."
    workingDir = repo.asFile
    commandLine(Bun.executable(), "scripts/export-native-strings.ts", "--platform", "android", "--check")
}
tasks.named("check") { dependsOn(checkNativeStrings) }

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

/** The server's integration logos, for debug fixtures that run with no server (`--ez admin-fixture true`). */
val fixtureIntegrationIcons = tasks.register<Sync>("fixtureIntegrationIcons") {
    from(repo.dir("server/data/integration-icons")) { include("*.png"); into("integration-icons") }
    into(layout.buildDirectory.dir("generated/fixtureAssets"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleMapStyles, BundleMapStyles::outputDir)
        // The About screen's credits, shared with the web.
        variant.sources.assets?.addStaticSourceDirectory(web.dir("src/lib/about/credits").asFile.path)
        if (variant.buildType == "debug") {
            variant.sources.assets?.addStaticSourceDirectory(layout.buildDirectory.dir("generated/fixtureAssets").get().asFile.path)
        }
    }
}
tasks.named("preBuild") { dependsOn(fixtureIntegrationIcons) }

/**
 * FCM (20h-b) from `app/google-services.json`, read here rather than through the google-services plugin. Without the
 * file every field is empty and the app runs with push off.
 */
fun firebaseFields(): Map<String, String> {
    val file = project.file("google-services.json")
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
