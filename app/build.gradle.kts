import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.licenseReport)
}

android {
    namespace = "com.fadcam"
    compileSdk = 36

    // Version suffix for debug (beta) builds.
    val DEBUG_VERSION_SUFFIX = "-beta10.7.2"

    val isBundle = gradle.startParameter.taskNames.any { it.lowercase().contains("bundle") }

    splits {
        abi {
            isEnable = !isBundle
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
        }
    }

    defaultConfig {
        applicationId = "com.trxshifat.fadcam"
        minSdk = 24
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 55
        versionName = "4.0.0"
        buildConfigField("boolean", "LITE_EDITION", "false")
        manifestPlaceholders["appLabel"] = "FadCam Pro"
        vectorDrawables.useSupportLibrary = true
        
        // Fix 16KB native library alignment for Android 15
        // Generate full native debug symbols so they can be uploaded to Play Console
        ndk {
            debugSymbolLevel = "FULL"
        }
    }

    signingConfigs {
        create("release") {
            val props = Properties()
            val propsFile = rootProject.file("local.properties")
            require(propsFile.exists()) {
                "local.properties is missing. It must define KEYSTORE_FILE, " +
                    "KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD."
            }
            propsFile.inputStream().use { props.load(it) }
            val keystoreFile = props.getProperty("KEYSTORE_FILE", "")
            require(keystoreFile.isNotEmpty() && file(keystoreFile).exists()) {
                "KEYSTORE_FILE in local.properties is missing or points at a file that " +
                    "does not exist. Release and debug builds are signed with this key."
            }
            storeFile = file(keystoreFile)
            storePassword = props.getProperty("KEYSTORE_PASSWORD", "")
            keyAlias = props.getProperty("KEY_ALIAS", "")
            keyPassword = props.getProperty("KEY_PASSWORD", "")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".beta"
            isDebuggable = true
            versionNameSuffix = DEBUG_VERSION_SUFFIX // Increment the beta version suffix for each release. Use `beta1` for the first beta release, then `beta2`, etc.
            resValue("string", "app_name", "FadCam Pro")
            // Debug APKs are signed with the release key too, so a beta install can be
            // updated in place by a release build. No fallback: see signingConfigs.
            signingConfig = signingConfigs.getByName("release")
        }
        
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            isDebuggable = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    // One flavor, named "default", so the task names stay assembleDefaultDebug / assembleDefaultRelease.
    // src/full holds the screen recorder, editor, streaming and other heavy features.
    flavorDimensions += "pro"
    productFlavors {
        create("default") {
            dimension = "pro"
        }
    }

    // APK output names: FadCam_v<versionName>-<abi>.apk
    applicationVariants.all {
        val displayVersion = versionName
        outputs.all {
            val output = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            val abiType = output.filters
                .firstOrNull { it.filterType == "ABI" }
                ?.identifier
                ?: "universal"
            output.outputFileName = "FadCam_v${displayVersion}-${abiType}.apk"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Core library desugaring: rewrites newer JDK APIs (java.time, java.util.stream,
        // java.util.function, Optional…) into implementations that run on the old API levels we
        // still support (minSdk 24). Without it, any java.time call throws NoClassDefFoundError
        // on Android 7.x even though it compiles fine. Charges a few KB after R8 shrinking.
        isCoreLibraryDesugaringEnabled = true
    }

    testOptions {
        unitTests {
            // Robolectric provides Android framework classes on the JVM.
            isIncludeAndroidResources = true
            all {
                // JVM tests run with a per-module working directory, so relative repo paths
                // do not resolve. Pass the module root explicitly for the source-hygiene
                // checks, which inspect real files.
                it.systemProperty("fadcamModuleDir", project.projectDir.absolutePath)
                it.systemProperty("fadcamRepoDir", project.rootDir.absolutePath)
            }
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    sourceSets {
        getByName("main") {
            java.srcDir("libs/AppLockLibrary/src/main/java")
            res.srcDir("libs/AppLockLibrary/src/main/res")
        }
        // NOTE: Removed setSrcDirs(emptyList()) to enable test source detection
        // getByName("test").java.setSrcDirs(emptyList<String>())
        // getByName("androidTest").java.setSrcDirs(emptyList<String>())
        
        getByName("default") {
            java.srcDir("src/full/java")
            assets.srcDir("src/full/assets")
        }
    }

    configurations.configureEach {
        // LiteRT declares Play Core's ai-delivery as a hard compile dependency, which
        // drags Play Services Tasks and Basement into every Full build. The detector
        // uses only the local interpreter and GPU delegate, never Play-delivered
        // models, so the Play stack is excluded rather than shipped.
        exclude(group = "com.google.android.play")
    }

    packaging {
        jniLibs {
            excludes += listOf("**/x86/**", "**/x86_64/**", "**/mips/**", "**/mips64/**")
            // OpenCV and ffmpeg-kit both bundle libc++_shared.so. Keep one copy.
            //
            // pickFirsts must be dropped for the spike build: pickFirsts wins over
            // excludes for the same path, so leaving it in would silently keep
            // libc++_shared.so in the APK and make the load test prove nothing.
            // libc++_shared.so and the OpenCV runtime now arrive with the download, so
            // there is nothing left to de-duplicate. Removing the pickFirsts entry matters:
            // it takes precedence over excludes for the same path, so leaving it in would
            // silently keep libc++_shared.so in the APK.
            // Every native library that ships as a downloadable asset is listed here. The
            // Java/C++ wrappers stay in the APK; only the .so files move out.
            excludes += listOf(
                "**/libc++_shared.so",
                "**/libopencv_java5.so",
                "**/libavcodec.so",
                "**/libavformat.so",
                "**/libavfilter.so",
                "**/libavdevice.so",
                "**/libavutil.so",
                "**/libswscale.so",
                "**/libswresample.so",
                "**/libffmpegkit.so",
                "**/libffmpegkit_abidetect.so",
            )
            // TEST HOOK, not a shipping path. Builds a Full APK with the libraries we
            // intend to move to downloadable assets left out, so AssetLoadSpikeTest can
            // prove they load from filesDir with no bundled copy to fall back on:
            //
            //   ./gradlew :app:assembleDefaultDebug -PspikeNoBundledNative=true
            //
            // Without the flag nothing changes. Removed by the PR that actually deletes
            // these libraries from the APK.
            if (project.hasProperty("spikeNoBundledNative")) {
                excludes += listOf(
                    "**/libopencv_java5.so",
                    "**/libavcodec.so",
                    "**/libavformat.so",
                    "**/libavfilter.so",
                    "**/libavdevice.so",
                    "**/libavutil.so",
                    "**/libswscale.so",
                    "**/libswresample.so",
                    "**/libffmpegkit.so",
                    "**/libffmpegkit_abidetect.so",
                    // Nothing else in the APK depends on it (LiteRT does not) and both
                    // OpenCV and ffmpeg do, so it has to ship inside the asset bundles.
                    "**/libc++_shared.so",
                )
            }
            // Enable 16KB page size alignment for Android 15 compatibility
            useLegacyPackaging = false
        }
        resources {
            excludes += listOf(
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/DEPENDENCIES",
                "META-INF/*.kotlin_module",
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "**/*.kotlin_metadata",
                "**/*.kotlin_builtins",
                "**/*.proto",
                "assets/PSDs/**"  // Exclude PSD source files from release APK
            )
        }
    }

    androidResources {
        // Resource XML is compiled into resources.arsc / binary XML and never read as
        // raw files at runtime, so it can be deflated like everything else. The old
        // noCompress("xml") kept every compiled XML uncompressed and, because the same
        // list applies APK-wide, bloated res/ by ~1 MB. Only keep extensions that are
        // genuinely memory-mapped (none here: assets are plain opens).
        additionalParameters.add("--no-version-vectors")
        // Ship only the locales this app actually translates. Without this, the merged
        // resources drag in ~80 extra translations that come from libraries (ExoPlayer
        // player controls, AppCompat action-mode labels, Material badge descriptions).
        // Our own UI has no values-* dirs for those languages, so those users already
        // fall back to English; this just stops bundling strings they cannot reach.
        // `resourceConfigurations` was removed in AGP 8.8; `localeFilters` replaces it.
        localeFilters.addAll(listOf(
            "en", "ar", "de", "el", "es", "et", "fr", "in", "it", "ps", "ru", "tr", "zh-rCN"
        ))
    }

    buildFeatures {
        buildConfig = true
    }

    licenseReport {
        // Reports are build artifacts. The plugin otherwise copies an HTML report
        // into src/main/assets/, which dirties tracked source on every build.
        copyHtmlReportToAssets = false
        copyJsonReportToAssets = false
        copyCsvReportToAssets = false
        copyTextReportToAssets = false
    }


    lint {
        checkReleaseBuilds = false
        disable += "MissingTranslation"
        // The AppLock password field is a phone affordance. This app is not a WearOS app,
        // but it declares android.hardware.type.watch as optional (see the manifest) so the
        // same APK can be sideloaded there, which makes lint treat every text input as a
        // Wear password prompt. Not applicable.
        disable += "WearPasswordInput"
    }
}

dependencies {
    // Backports for newer JDK APIs on old API levels — pairs with isCoreLibraryDesugaringEnabled.
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    implementation(libs.activity)
    implementation(libs.appintro.v631)
    implementation(libs.appcompat)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.core)
    implementation(libs.camerax.extensions)
    implementation(libs.camerax.view)
    implementation(libs.zxing.android.embedded)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.video)
    implementation(libs.constraintlayout)
    implementation(libs.gridlayout)
    implementation(libs.core.ktx)
    implementation(libs.androidx.biometric)
    // Media3 ExoPlayer for playback (replacing deprecated exoplayer2)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    // Media3 Transformer + Effect for Faditor Mini video editing
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    // AndroidX Media for MediaStyle notifications
    implementation(libs.media)
    implementation(libs.glide)
    implementation(libs.gson)
    implementation(libs.lottie)
    implementation(libs.material)
    implementation(libs.navigation.fragment.ktx)
    implementation(libs.navigation.ui.ktx)
    implementation(libs.okhttp)
    // On-device object detection (RF-DETR Nano via LiteRT) + OpenCV (MOG2).
    //
    // Model source (Apache-2.0):
    //   https://huggingface.co/litert-community/RF-DETR-Nano-LiteRT
    //   https://github.com/roboflow/rf-detr
    // The two .tflite graphs are NOT in the repo: they are downloadable assets, built
    // and published from fadsec-lab/fadcam-assets. See that repo's README.
    add("defaultImplementation", libs.litert)
    add("defaultImplementation", libs.litert.api)
    add("defaultImplementation", libs.litert.gpu)
    add("defaultImplementation", libs.opencv.android)
    implementation(libs.osmdroid.android)
    implementation(libs.osmdroid.wms)
    implementation(libs.swiperefreshlayout)
    implementation(libs.viewpager2)
    implementation(libs.lifecycle.process)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)
    implementation(libs.core.splashscreen)
    implementation(libs.documentfile)
    implementation(libs.localbroadcastmanager)
    implementation(libs.room.runtime)
    
    // Media3 for fragmented MP4 muxing (patched for live streaming via composite build)
    implementation(libs.media3.muxer)
    implementation(libs.media3.common)
    implementation(libs.media3.container)
    
    // NanoHTTPD for HTTP streaming server
    implementation(libs.nanohttpd.core)

    annotationProcessor(libs.compiler)
    annotationProcessor(libs.room.compiler)

    // ffmpeg-kit: used by src/full (editor, remux, merge, duration probe, fix-video)
    add("defaultImplementation", mapOf("name" to "ffmpeg-kit-full-6.0-2.LTS", "ext" to "aar"))
    implementation(libs.smart.exception.java)
    implementation(fileTree(mapOf("dir" to "libs/aar", "include" to listOf("*.aar"))))

    // Unit Testing Dependencies (Local JVM tests - fast, no device needed)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation("org.mockito:mockito-core:5.2.0")
    testImplementation("org.mockito.kotlin:mockito-kotlin:5.1.0")
    testImplementation("org.json:json:20240303")

    // Android Instrumented Testing (runs on device/emulator)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}

// ---------------------------------------------------------------------------
// Open source licenses
// ---------------------------------------------------------------------------
// Each APK must list exactly the libraries it actually contains, so the report is
// generated per variant rather than once for the whole project: a Lite build must
// not credit the Full-only libraries, and a disguised Pro build must not either.
//
// Output goes to build/, never src/main/assets/, so building cannot dirty tracked
// source.
abstract class PrepareLicenseAsset : DefaultTask() {

    @get:InputFile
    abstract val report: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.mkdirs()
        report.get().asFile.copyTo(File(out, "open_source_licenses.json"), overwrite = true)
    }
}

androidComponents {
    onVariants { variant ->
        val cap = variant.name.replaceFirstChar { it.uppercase() }
        // The plugin writes every variant's report into one shared directory by
        // default. That makes the variants clash over the same output location, which
        // Gradle rejects as an implicit dependency, so each variant is redirected to
        // its own directory.
        val reportDir = layout.buildDirectory.dir("reports/licenses/${variant.name}")
        // Matched by name and configured reflectively: the plugin keeps its task type
        // internal. outputDir is the only property needed, and it is public on the
        // instance.
        tasks.matching { it.name == "license${cap}Report" }.configureEach {
            try {
                javaClass.getMethod("setOutputDir", File::class.java)
                    .invoke(this, reportDir.get().asFile)
            } catch (e: NoSuchMethodException) {
                logger.warn("License report task has no setOutputDir; reports may collide")
            }
        }

        val prepare = tasks.register<PrepareLicenseAsset>("prepare${cap}LicenseAsset") {
            group = "reporting"
            description = "Copies the license report for the ${variant.name} variant onto its asset path."
            dependsOn("license${cap}Report")
            report.set(reportDir.map { it.file("license${cap}Report.json") })
            outputDir.set(layout.buildDirectory.dir("generated/licenses/${variant.name}"))
        }
        // Registers the directory for this variant only; AGP wires the dependency.
        variant.sources.assets?.addGeneratedSourceDirectory(prepare) { it.outputDir }
    }
}
