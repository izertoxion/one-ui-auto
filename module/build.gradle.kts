plugins {
    id("com.android.application")
}

android {
    namespace = "dev.izer.oneuiauto"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.izer.oneuiauto"
        minSdk = 33
        targetSdk = 37
        versionCode = 7
        versionName = "0.6.0"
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

}

kotlin {
    jvmToolchain(21)
}

dependencies {
    // API Xposed, fournie par Vector à l'exécution
    compileOnly(files("libs/api-82.jar"))
}
