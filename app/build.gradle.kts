import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
}

// Versão do app: muda só no arquivo versao.properties.
val versao: String = Properties().apply {
    rootProject.file("versao.properties").reader(Charsets.UTF_8).use { load(it) }
}.getProperty("versao").trim()
val partes: List<Int> = versao.split(".").map { it.toInt() }
// 1.2.3 vira 10203. O Android usa este número para saber qual versão é mais nova.
val codigo: Int = partes[0] * 10000 + partes[1] * 100 + partes[2]

// A chave de assinatura nunca fica nos arquivos do projeto: chega pelos "Secrets" na hora de montar.
val keystorePath: String? = System.getenv("ANDROID_KEYSTORE_PATH")

// Selo que protege as pigcoins do backup. É calculado a partir da chave de assinatura, sem expor a chave.
val selo: String = MessageDigest.getInstance("SHA-256").run {
    update("porquinho-rosa:selo:v1:".toByteArray())
    if (keystorePath != null) update(File(keystorePath).readBytes())
    digest().joinToString("") { b -> String.format("%02x", b) }
}
// Nome do repositório (dono/nome), usado para procurar versões novas. O GitHub Actions preenche sozinho.
val repo: String = (System.getenv("GITHUB_REPOSITORY") ?: "").trim()
    .let { if (Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$").matches(it)) it else "" }

android {
    namespace = "com.porquinhorosa.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.porquinhorosa.app"
        minSdk = 24
        targetSdk = 35
        versionCode = codigo
        versionName = versao
        buildConfigField("String", "SELO", "\"$selo\"")
        buildConfigField("String", "REPO", "\"$repo\"")
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.core:core:1.13.1")
}
