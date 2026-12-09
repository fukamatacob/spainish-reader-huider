plugins {
    id("com.android.library")
}

android {
    namespace = "net.awkay.spanishreader.integration.core"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

val sharedAssets = rootProject.file(
    "${rootProject.extra["readerBuildResourcesRoot"]}/core/src/main/assets"
)
if (sharedAssets != file("src/main/assets")) {
    extensions.getByType<com.android.build.api.dsl.LibraryExtension>()
        .sourceSets.getByName("main").assets.directories.add(sharedAssets.absolutePath)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("org.commonmark:commonmark:0.33.0")
    implementation("org.readium.kotlin-toolkit:readium-shared:3.4.0")
    implementation("org.readium.kotlin-toolkit:readium-streamer:3.4.0")
    implementation("org.jsoup:jsoup:1.23.2")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit:2.4.20")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")

    androidTestImplementation("androidx.test:runner:1.5.0")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:core-ktx:1.7.0")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
}

/**
 * JVM-only batch evaluation over the production Language Core sources.
 * It is a test-source runner, not part of the Android app or APK.
 */
tasks.register<org.gradle.api.tasks.JavaExec>("linguisticHarness") {
    group = "verification"
    description = "Run the JVM Linguistic Core batch evaluator"
    dependsOn("compileDebugUnitTestKotlin", "bundleLibRuntimeToDirDebug")
    val testRuntime = configurations.getByName("debugUnitTestRuntimeClasspath")
    val externalRuntime = testRuntime.incoming.artifactView {
        componentFilter { component ->
            component !is org.gradle.api.artifacts.component.ProjectComponentIdentifier
        }
    }.files
    classpath = files(
        layout.buildDirectory.dir("intermediates/runtime_library_classes_dir/debug/bundleLibRuntimeToDirDebug"),
        layout.buildDirectory.dir("intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes"),
        externalRuntime,
    )
    mainClass.set("net.awkay.spanishreader.linguistic.LinguisticBatchRunnerKt")
    workingDir = rootProject.projectDir
    doFirst {
        fun required(name: String): String =
            project.findProperty(name)?.toString()
                ?: throw org.gradle.api.GradleException("missing -P$name")
        val harnessArgs = mutableListOf(
            "--pack", required("harnessPack"),
            "--expressions", required("harnessExpressions"),
            "--forms", required("harnessForms"),
            "--input", required("harnessInput"),
            "--output", required("harnessOutput"),
            "--manifest", required("harnessManifest"),
        )
        project.findProperty("harnessPackVersion")?.toString()?.let {
            harnessArgs += listOf("--pack-version", it)
        }
        project.findProperty("harnessEngineCommit")?.toString()?.let {
            harnessArgs += listOf("--engine-commit", it)
        }
        (this as org.gradle.api.tasks.JavaExec).setArgs(harnessArgs)
    }
}

/** Offline scorer: predictions and gold are separate files; it never calls the core. */
tasks.register<org.gradle.api.tasks.JavaExec>("linguisticScore") {
    group = "verification"
    description = "Score Linguistic Core predictions against a separate gold TSV"
    dependsOn("compileDebugUnitTestKotlin", "bundleLibRuntimeToDirDebug")
    val testRuntime = configurations.getByName("debugUnitTestRuntimeClasspath")
    val externalRuntime = testRuntime.incoming.artifactView {
        componentFilter { component ->
            component !is org.gradle.api.artifacts.component.ProjectComponentIdentifier
        }
    }.files
    classpath = files(
        layout.buildDirectory.dir("intermediates/runtime_library_classes_dir/debug/bundleLibRuntimeToDirDebug"),
        layout.buildDirectory.dir("intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes"),
        externalRuntime,
    )
    mainClass.set("net.awkay.spanishreader.linguistic.LinguisticScorerKt")
    workingDir = rootProject.projectDir
    doFirst {
        fun required(name: String): String =
            project.findProperty(name)?.toString()
                ?: throw org.gradle.api.GradleException("missing -P$name")
        val scoreArgs = mutableListOf(
            "--predictions", required("scorePredictions"),
            "--gold", required("scoreGold"),
            "--gold-manifest", required("scoreGoldManifest"),
            "--manifest", required("scoreManifest"),
            "--mode", project.findProperty("scoreMode")?.toString() ?: "development",
            "--output", required("scoreOutput"),
        )
        project.findProperty("scoreSenseMapping")?.toString()?.let {
            scoreArgs += listOf("--sense-mapping", it)
        }
        project.findProperty("scoreAdjudication")?.toString()?.let {
            scoreArgs += listOf("--adjudication", it)
        }
        (this as org.gradle.api.tasks.JavaExec).setArgs(scoreArgs)
    }
}
