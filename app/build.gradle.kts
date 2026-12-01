plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.mizzenmast.second"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "dev.mizzenmast.second"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.ktx)

    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.play.services.code.scanner)

    // --- added for theming, app lock and encrypted Drive backup ---

    // AnimatedContent / AnimatedVisibility (version comes from the Compose BOM)
    implementation("androidx.compose.animation:animation")

    // BiometricPrompt. It needs a FragmentActivity host, which is why
    // MainActivity extends FragmentActivity rather than ComponentActivity.
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.6")

    // Identity/AuthorizationClient — the current way to get a Drive OAuth
    // token. The older GoogleSignIn API is deprecated.
    implementation("com.google.android.gms:play-services-auth:21.3.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
