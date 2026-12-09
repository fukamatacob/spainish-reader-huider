plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Keep release packaging disabled until #41.
androidComponents {
    beforeVariants(selector().withBuildType("release")) { variant ->
        variant.enable = false
        variant.hostTests.forEach { it.value.enable = false }
    }
}

android {
    namespace = "net.awkay.spanishreader.integration"
    compileSdk = 37

    defaultConfig {
        applicationId = "net.awkay.spanishreader.integration.anchored"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "0.3.1-ux1-int1"
        versionNameSuffix = "-lc-anchored-experimental"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["applicationClass"] =
            "net.awkay.spanishreader.integration.AnchoredIntegrationApplication"
        ndk {
            abiFilters += "arm64-v8a"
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

// Keep the established on-disk resource and source layout.
val anchoredSources = "src/lcAnchoredExperimental"
val resourceRoot = rootProject.file(rootProject.extra["readerBuildResourcesRoot"] as String)
val anchoredResources = resourceRoot.resolve("app/$anchoredSources")

android.sourceSets.getByName("main") {
    java.directories.add("$anchoredSources/kotlin")
    kotlin.directories.add("$anchoredSources/kotlin")
    assets.directories.add(anchoredResources.resolve("assets").absolutePath)
    jniLibs.directories.add(anchoredResources.resolve("jniLibs").absolutePath)
}
android.sourceSets.getByName("test") {
    java.directories.add("$anchoredSources/test/kotlin")
    kotlin.directories.add("$anchoredSources/test/kotlin")
}
android.sourceSets.getByName("androidTest") {
    java.directories.add("$anchoredSources/androidTest/kotlin")
    kotlin.directories.add("$anchoredSources/androidTest/kotlin")
}
tasks.withType<Test>().configureEach {
    systemProperty("readerBuildResources", resourceRoot.absolutePath)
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

    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")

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
