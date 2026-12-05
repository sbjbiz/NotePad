plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.sbjbiz.notepad"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.sbjbiz.notepad"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    signingConfigs {
        // The keystore file itself is the secret (GitHub secret KEYSTORE_B64), so a fixed password is fine here.
        create("release") {
            storeFile = file("release.jks")
            storePassword = "notepad-key"
            keyAlias = "notepad"
            keyPassword = "notepad-key"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
