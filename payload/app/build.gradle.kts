import org.gradle.kotlin.dsl.coreLibraryDesugaring

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
    kotlin("plugin.serialization") version "2.2.0"
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
    id("kotlin-kapt")
}

android {
    namespace = "org.openmw"
    compileSdk = 35
    ndkVersion = "27.2.12479018"
    buildToolsVersion = "35.0.0"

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
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                          "proguard-rules.pro"
            )
            externalNativeBuild {
                cmake {
                    arguments(
                        "-DCMAKE_CXX_FLAGS=-fvisibility=hidden",
                        "-fvisibility-inlines-hidden",
                        "-DCMAKE_VERBOSE_MAKEFILE=ON"
                    )
                }
            }
        }
        debug {
            /*isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                          "proguard-rules.pro"
            )
            isJniDebuggable = false*/
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures {
        compose = true
        viewBinding = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "2.2.0"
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
        }
    }
    dependenciesInfo {
        includeInApk = true
        includeInBundle = true
    }
}

dependencies {
    // androidx/ktx
    implementation(libs.core.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.runner)
    implementation(libs.androidx.espresso.core)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.concurrent.futures)
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.2") // support some java8 features

    // compose
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.coil.compose)
    implementation(libs.coil.svg)
    implementation("io.coil-kt:coil-gif:2.6.0")
    implementation(libs.reorderable)
    implementation(libs.colorpicker.compose)

    // compose adaptive
    implementation("androidx.compose.material3.adaptive:adaptive:1.1.0")
    implementation("androidx.compose.material3:material3-adaptive-navigation-suite:1.3.1")
    implementation("androidx.compose.material3.adaptive:adaptive-layout:1.1.0")
    implementation("androidx.compose.material3.adaptive:adaptive-navigation:1.1.0")

    // Hilt injector
    implementation("com.google.dagger:hilt-android:2.56.2")
    ksp("com.google.dagger:hilt-android-compiler:2.56.2")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // data store
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.datastore)
    val okkvVersion = "1.3.5" // key-value storage framework (can use sharedprefs, mmkv or datastore)
    implementation("com.github.heyanLE.okkv2:okkv2-core:$okkvVersion")
    implementation("com.github.heyanLE.okkv2:okkv2-mmkv:$okkvVersion")
    implementation("com.github.heyanLE.okkv2:okkv2-compose:$okkvVersion")
    implementation("com.github.heyanLE.okkv2:okkv2-serialization:$okkvVersion")

    // web/parse
    implementation(libs.androidx.webkit)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.gson)
    implementation(libs.protobuf.javalite)
    implementation(libs.guava)

    // lazy to organize XD
    implementation(libs.relinker)
    implementation(libs.androidx.window)
    implementation(libs.apache.commons.compress)
    implementation("com.nomanr:animate-compose:0.0.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6")
    //implementation(libs.mosaic.runtime)
    implementation(libs.core)
    implementation(libs.xz)
    implementation(libs.org.eclipse.jgit)
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("androidx.sqlite:sqlite-bundled:2.5.2")
    implementation("com.google.accompanist:accompanist-pager:0.32.0")
    implementation("com.google.accompanist:accompanist-pager-indicators:0.32.0")
    implementation("com.github.omicronapps:7-Zip-JBinding-4Android:Release-16.02-2.02")
    implementation("com.github.junrar:junrar:v7.5.5")
    implementation("net.lingala.zip4j:zip4j:2.11.5")
    implementation("com.github.hzy3774:AndroidP7zip:v1.7.2")

    // rooms
    val room_version = "2.7.2"
    implementation("androidx.room:room-runtime:$room_version")
    kapt("androidx.room:room-compiler:$room_version")  // Changed to kapt
    implementation("androidx.room:room-ktx:$room_version")

    // test
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)


}
