plugins {
    id("com.android.library")
}

android {
    namespace = "walkie.talkie.runtime"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        minSdk = 30
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            isMinifyEnabled = false
        }
    }

    flavorDimensions += listOf("R")
    productFlavors {
        create("devel") { dimension = "R" }
        create("alpha") { dimension = "R" }
        create("beta") { dimension = "R" }
        create("ship") { dimension = "R" }
        create("custom") { dimension = "R" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildToolsVersion = "36.0.0"
}

dependencies {
    implementation(project(":talkie-api"))
    implementation(project(":util"))
    implementation(project(":util-api"))
}
