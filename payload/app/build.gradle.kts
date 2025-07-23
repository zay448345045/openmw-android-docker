plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    kotlin("plugin.serialization") version "2.2.0"
    kotlin("kapt")
    //id("app.cash.sqldelight") version "2.1.0"
    //id("com.chaquo.python")
}

/*
sqldelight {
    databases {
        create("ModDatabase") {
            packageName.set("org.openmw.utils")
            schemaOutputDirectory.set(file("src/main/sqldelight/databases"))
        }
    }
}

 */

android {
    namespace = "org.openmw"
    compileSdk = 35

    /*
    flavorDimensions += "pyVersion"
    productFlavors {
        create("py313") { dimension = "pyVersion" }
    }
     */

    defaultConfig {
        applicationId = "com.alpha3.launcher"
        minSdk = 24

        targetSdk = 35
        versionCode = 2
        versionName = "2.7"

        ndk {
            //noinspection ChromeOsAbiSupport
            abiFilters += listOf("arm64-v8a")
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
        multiDexEnabled = true

        /*
        chaquopy {
            defaultConfig {
                version = "3.13" // Use a supported Python version
                // Optionally specify Python packages to include
                pip {
                    install("coloredlogs >= 15.0.1")
                    install("desktop-notifier >= 6.1.0")
                    install("pycryptodomex >= 3.21.0")
                    install("pycurl >= 7.45.3")
                    install("pydantic<2")
                    //install("pyperl")
                    //install("pydantic >= 2.11.5")
                    //install("pydantic-core >= 2.33.2")
                    install("platformdirs >= 4.3.6")
                    install("curldl >= 1.0.1")
                    install("requests")
                    install("pwinput >= 1.0.3")
                    install("websockets >= 14.1")
                    install("certifi >= 2024.12.14")
                    install("beautifulsoup4 >= 4.12.3")
                    install("typer >= 0.15.2")
                    install("click == 8.1.8")
                    install("toml >= 0.10.2")
                }
            }
        }
         */
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                          "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                          "proguard-rules.pro"
            )
            isJniDebuggable = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        viewBinding = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.1"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = true
            //keepDebugSymbols += "**/*.so"
        }
    }
    sourceSets {
        getByName("main") {
            jniLibs.srcDirs("src/main/jniLibs")
            //assets.srcDirs("src/main/python")
        }
    }
    dependenciesInfo {
        includeInApk = true
        includeInBundle = true
    }
    ndkVersion = "27.2.12479018"
    buildToolsVersion = "35.0.0"
}

dependencies {
    val room_version = "2.7.2"

    implementation("androidx.room:room-runtime:$room_version")
    kapt("androidx.room:room-compiler:$room_version")  // Changed to kapt
    implementation("androidx.room:room-ktx:$room_version")
    implementation("androidx.sqlite:sqlite-bundled:2.5.2")
    implementation("com.google.accompanist:accompanist-pager:0.32.0")
    implementation("com.google.accompanist:accompanist-pager-indicators:0.32.0")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.datastore)
    implementation(libs.protobuf.javalite)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.runner)
    implementation(libs.androidx.espresso.core)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.concurrent.futures)
    implementation(libs.guava)
    implementation(libs.androidx.webkit)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.gson)
    implementation(libs.coil.compose)
    implementation(libs.coil.svg)
    implementation(libs.core.ktx)
    implementation(libs.reorderable)
    implementation(libs.relinker)
    implementation(libs.androidx.window)
    implementation(libs.colorpicker.compose)
    implementation(libs.apache.commons.compress)
    implementation(libs.androidx.material.icons.extended)
    implementation("com.github.khushpanchal:Ketch:2.0.5")
    implementation("com.nomanr:animate-compose:0.0.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6")
    implementation("net.sf.sevenzipjbinding:sevenzipjbinding:16.02-2.01")
    implementation("io.coil-kt:coil-gif:2.6.0")
    //implementation(libs.mosaic.runtime)
    implementation(libs.core)
    implementation(libs.xz)
    implementation(libs.org.eclipse.jgit)
    implementation("com.google.mlkit:translate:17.0.3")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
