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

android {
    namespace = "app.parchment"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.parchment"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            ndk { abiFilters += "arm64-v8a" }
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // Read with ranges by the bundled-asset interceptor, which needs a seekable file.
        noCompress += "pmtiles"
        // Lists English and Español on the system's per-app language page.
        generateLocaleConfig = true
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
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.datastore.preferences)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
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
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.tink.android)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.room.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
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
        val bun = listOf("/usr/local/bin/bun", "/opt/homebrew/bin/bun", "${System.getProperty("user.home")}/.bun/bin/bun")
            .firstOrNull { File(it).canExecute() } ?: "bun"
        exec.exec {
            workingDir = webDir.get().asFile
            commandLine(bun, "run", "export:styles")
            standardOutput = OutputStream.nullOutputStream()
        }
    }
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

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleMapStyles, BundleMapStyles::outputDir)
    }
}
