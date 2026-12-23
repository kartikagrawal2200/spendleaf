plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Address of the SpendLeaf AI backend (see spendleaf-ai-backend/). Set in gradle.properties.
// The Gemini API key is NEVER stored in the app; it lives only on that server.
val aiBaseUrl: String = (project.findProperty("SPENDLEAF_AI_URL") as String?)?.trim().orEmpty()
val aiAppToken: String = (project.findProperty("SPENDLEAF_AI_TOKEN") as String?)?.trim().orEmpty()

android {
    namespace = "com.kapex.spend"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.kapex.spend"
        minSdk = 26
        targetSdk = 34
        // versionCode = major*10000 + minor*100 + patch, so 2.2.1 -> 20201. It must only ever go UP between releases.
        versionCode = 20201
        versionName = "2.2.1"

        buildConfigField("String", "AI_BASE_URL", "\"$aiBaseUrl\"")
        buildConfigField("String", "AI_APP_TOKEN", "\"$aiAppToken\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true // needed for AI_BASE_URL / AI_APP_TOKEN above
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    testImplementation("junit:junit:4.13.2")
}
