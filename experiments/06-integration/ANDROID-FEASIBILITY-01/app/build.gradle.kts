plugins {
    id("com.android.application")
}

android {
    namespace = "net.awkay.spanishreader.diagnostic"
    compileSdk = 37

    defaultConfig {
        applicationId = "net.awkay.spanishreader.diagnostic"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-android-feasibility-01"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
        }
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
}
