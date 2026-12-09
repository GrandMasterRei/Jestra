plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.jestra"

    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.jestra"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        javaCompileOptions {
            annotationProcessorOptions {
                arguments["room.schemaLocation"] = "$projectDir/schemas"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true

            optimization {
                enable = true
                packageScope = setOf(
                    "androidx.**",
                    "kotlin.**",
                    "kotlinx.**"
                )
            }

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

    // JVM üzerinde Android kaynaklarını kullanabilen test ayarları
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }

    // Lint ayarları
    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
        lintConfig = file("lint.xml")
        htmlReport = true
        htmlOutput = file("build/reports/lint-results.html")
    }
}

dependencies {
    // Mevcut Android kütüphaneleri
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)

    // Room Veritabanı (SQLite ORM)
    implementation(libs.room.runtime)
    annotationProcessor(libs.room.compiler)

    // REST API & HTTP/2 Disk Önbellek (Retrofit + OkHttp + Gson)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)

    // ViewModel & LiveData
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.lifecycle.livedata)

    // CameraX + ML Kit Barkod Okuyucu
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.mlkit.barcode.scanning)

    // CameraX ListenableFuture için hafif bağımlılık
    implementation(libs.concurrent.futures)

    // Unit Test Kütüphaneleri
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.ext.junit)
    testImplementation(libs.room.testing)

    // Instrumentation Test Kütüphaneleri
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}