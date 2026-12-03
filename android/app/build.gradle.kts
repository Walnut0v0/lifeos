plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "io.lifeos.focuslab"
    compileSdk = 35
    defaultConfig {
        applicationId = "io.lifeos.focuslab"
        minSdk = 26
        targetSdk = 35
        versionCode = 49
        versionName = "0.4.18-alpha"
    }
    flavorDimensions += "connectivity"
    productFlavors {
        create("lab") { dimension = "connectivity" }
        create("online") { dimension = "connectivity" }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.compose.material3:material3:1.3.2")
    implementation("androidx.compose.ui:ui:1.7.8")
    implementation("androidx.compose.foundation:foundation:1.7.8")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    "onlineImplementation"("androidx.work:work-runtime-ktx:2.10.1")
    "onlineImplementation"("com.google.android.gms:play-services-auth:22.0.0")
}
