plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.oneui.auto"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.oneui.auto"
        minSdk = 33
        targetSdk = 37
        versionCode = 11
        versionName = "2.6.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")     // même signature que la version d'essai : mise à jour sans rien perdre
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(libs.compose.runtime)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.animation)
    implementation(libs.activity.compose)
    implementation(libs.activity.ktx)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    // style ColorOS de l'appli du téléphone (l'écran de la voiture n'en dépend pas)
    implementation(libs.coui.ui)
    implementation(libs.coui.preference)
    implementation(libs.coui.blur)
    implementation(libs.coui.icons)
    implementation(libs.coui.nav)
    // le câble dans Android Auto (dev.izer.oneuiauto) : l'API Xposed est fournie par LSPosed ou Vector à l'exécution
    compileOnly(files("libs/api-82.jar"))
}
