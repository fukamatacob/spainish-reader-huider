plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

/**
 * LC-READER-EXPERIMENTAL-01 opt-in.
 *
 * Default (absent/false): the ordinary Reader build. Its applicationId,
 * behaviour, dependencies, assets, JNI libraries and default source set are
 * exactly the accepted INT0 build.
 *
 * True: the experimental build. It gains a separate applicationId suffix, its
 * own source set, the accepted #131 engine, the ARM64 Bergamot JNI bridge, the
 * ONNX Runtime dependency and the local heavy assets. It is never part of a
 * release build.
 */
val lcAnchoredExperimental = providers.gradleProperty("lcAnchoredExperimental")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)
    .get()

/*
 * The experimental variant is excluded at the AGP variant level, not by matching
 * a task name. When the opt-in property is present, every release variant is
 * reported as not buildable, so no release APK/AAB of the experimental build can
 * be produced by any task spelling (assembleRelease, bundleRelease, a wildcard,
 * an IDE or a dependency on the variant). The ordinary build keeps both variants.
 */
if (lcAnchoredExperimental) {
    androidComponents {
        // The application variant and its unit-test variant are both disabled,
        // so no release artifact or release test variant of the experimental
        // build can be produced.
        beforeVariants(selector().withBuildType("release")) { variant ->
            variant.enable = false
            variant.hostTests.forEach { it.value.enable = false }
        }
    }
}

android {
    namespace = "net.awkay.spanishreader.integration"
    compileSdk = 37

    defaultConfig {
        applicationId = "net.awkay.spanishreader.integration"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "0.3.1-ux1-int1"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The ordinary build keeps the accepted application class; the
        // experimental build substitutes its own subclass through this
        // placeholder, so the product manifest has no experimental reference.
        manifestPlaceholders["applicationClass"] =
            if (lcAnchoredExperimental) {
                "net.awkay.spanishreader.integration.AnchoredIntegrationApplication"
            } else {
                "net.awkay.spanishreader.integration.IntegrationApplication"
            }
    }

    /**
     * The experimental variant must never collide with the ordinary Reader: a
     * distinct applicationId gives it separate app-private data, so it cannot be
     * installed over the accepted build.
     */
    if (lcAnchoredExperimental) {
        defaultConfig {
            applicationId = "net.awkay.spanishreader.integration.anchored"
            versionNameSuffix = "-lc-anchored-experimental"
            ndk {
                abiFilters += listOf("arm64-v8a")
            }
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

/**
 * The experimental source set carries the ported #131 engine and its Reader
 * binding. Nothing here is visible to the ordinary build.
 */
if (lcAnchoredExperimental) {
    // Merge the experimental source set into main rather than adding a new
    // variant, so the existing INT0 Gradle graph and product sources are intact.
    // The Kotlin plugin reads the suffixed "kotlin" directory in addition to
    // AGP's "java" one, so both are declared.
    android.sourceSets.getByName("main") {
        java.directories.add("src/lcAnchoredExperimental/kotlin")
        kotlin.directories.add("src/lcAnchoredExperimental/kotlin")
        assets.directories.add("src/lcAnchoredExperimental/assets")
        jniLibs.directories.add("src/lcAnchoredExperimental/jniLibs")
    }
    android.sourceSets.getByName("test") {
        java.directories.add("src/lcAnchoredExperimental/test/kotlin")
        kotlin.directories.add("src/lcAnchoredExperimental/test/kotlin")
    }
    // On-device verification of the real runtime with the accepted assets.
    android.sourceSets.getByName("androidTest") {
        java.directories.add("src/lcAnchoredExperimental/androidTest/kotlin")
        kotlin.directories.add("src/lcAnchoredExperimental/androidTest/kotlin")
    }
    android.buildFeatures.buildConfig = true
}

// Android uses the JVM stdlib shipped with Klead. Some older Compose metadata
// also requests the legacy common-only module, which supplies no Android classes.
configurations.configureEach {
    exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-common")
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(project(":core"))
    implementation(project(":web"))
    implementation(project(":llm"))
    implementation(project(":secure"))

    // The experimental runtime only. ONNX Runtime Android 1.22.0 is the accepted
    // dependency from #131; the ordinary build keeps its existing dependency set.
    if (lcAnchoredExperimental) {
        implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    }

    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    // Already used by :core, :llm and :secure test sources; needed here for
    // deterministic virtual-time coroutine tests of the Vocabulary loader.
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:runner:1.5.0")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}
