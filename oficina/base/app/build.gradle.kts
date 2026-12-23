import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// A CLI escreve identidade.properties; a chave de assinatura vem do ambiente.
val identidade = Properties().apply { rootProject.file("identidade.properties").reader().use { load(it) } }

android {
    namespace = "noma"
    compileSdk = 36
    defaultConfig {
        applicationId = identidade.getProperty("id")
        minSdk = 26
        targetSdk = 36
        versionCode = identidade.getProperty("versao", "1").toInt()
        versionName = "1.$versionCode"
        resValue("string", "nome_do_app", identidade.getProperty("nome"))
    }
    signingConfigs {
        create("noma") {
            storeFile = file(System.getenv("NOMA_CHAVE") ?: "${System.getProperty("user.home")}/.android/debug.keystore")
            storePassword = System.getenv("NOMA_CHAVE_SENHA") ?: "android"
            keyAlias = System.getenv("NOMA_CHAVE_NOME") ?: "androiddebugkey"
            keyPassword = System.getenv("NOMA_CHAVE_SENHA") ?: "android"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs["noma"]
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures { compose = true; resValues = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    lint { checkReleaseBuilds = false }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api", "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi", "androidx.compose.animation.ExperimentalAnimationApi",
            "androidx.compose.ui.text.ExperimentalTextApi",
        )
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
}
