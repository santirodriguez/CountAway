plugins {
    id("com.android.application")
}

android {
    namespace = "com.santiagorodriguez.countaway"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.santiagorodriguez.countaway"
        minSdk = 26
        targetSdk = 36
        versionCode = 19
        versionName = "1.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        // Opt-in QA install. Keep normal builds and distribution variants unchanged.
        if (providers.gradleProperty("countAwayPreview").orNull == "true") {
            val releaseType = getByName("release")
            create("preview") {
                initWith(releaseType)
                applicationIdSuffix = ".preview"
                signingConfig = signingConfigs.getByName("debug")
                isDebuggable = false
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    bundle {
        language { enableSplit = false }
    }

    androidResources {
        generateLocaleConfig = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")

    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
