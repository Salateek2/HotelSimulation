plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.hotelsimulation"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.example.hotelsimulation"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.appcompat)
    implementation(libs.material)
    implementation(libs.activity)
    implementation(libs.constraintlayout)
    implementation("org.greenrobot:eventbus:3.3.1")
    testImplementation(libs.junit)
    // Android's org.json is a stub in local unit tests; use the real one so SaveCodec can be tested.
    testImplementation("org.json:json:20240303")
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.espresso.core)
}