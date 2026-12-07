import java.util.Properties

val localProps = Properties().also { props ->
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
}

// Credenciales del keystore de release. El archivo esta en .gitignore: cada maquina
// tiene el suyo, apuntando a su propia copia del .jks. Si no existe, el build sigue
// funcionando y la variante release simplemente queda sin firmar.
val keystoreProps = Properties().also { props ->
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { props.load(it) }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "com.example.cuentaconmigo"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        // Identidad permanente de la app para Android. Deriva de daniospina9.github.io,
        // el subdominio de GitHub Pages asociado a la cuenta, invertido segun la
        // convencion de Android. Cambiarlo despues de distribuir crea una app distinta
        // y hace que los usuarios pierdan sus datos: no se toca.
        //
        // `namespace` (el paquete Kotlin) queda en com.example.cuentaconmigo a
        // proposito: cambiarlo renombraria los schemas exportados de Room y no aporta
        // nada, porque no forma parte de la identidad publica de la app.
        applicationId = "io.github.daniospina9.cuentaconmigo"
        minSdk = 24
        targetSdk = 36
        versionCode = 10
        versionName = "1.8.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Default is the author's public Worker; override AI_PROXY_URL in local.properties
        // to use your own deployment of proxy/.
        buildConfigField(
            "String",
            "AI_PROXY_URL",
            "\"${localProps.getProperty("AI_PROXY_URL", "https://cuentaconmigo-proxy.daniospina9.workers.dev").trimEnd('/')}\""
        )
        // URL del manifiesto de versión remota. Queda horneada en cada APK publicado:
        // cambiarla rompe la compatibilidad con builds ya distribuidas, así que no se
        // toca (no es configurable por local.properties a propósito).
        buildConfigField(
            "String",
            "UPDATE_MANIFEST_URL",
            "\"https://daniospina9.github.io/releases/cuentaconmigo/version.json\""
        )
    }

    signingConfigs {
        // Solo se declara si hay credenciales disponibles, para que clonar el repo sin
        // keystore.properties siga permitiendo compilar.
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Null cuando no hay keystore configurado: el APK sale sin firmar en vez de
            // romper el build. Un APK sin firmar no se instala, asi que el error aparece
            // al intentar instalarlo, no al compilar.
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.text.google.fonts)
    implementation(libs.androidx.navigation.compose)

    // Room
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // HTTP client (AI proxy, update check)
    implementation(libs.okhttp)

    testImplementation(libs.junit)
    // org.json en la JVM: en unit tests puros (sin Robolectric) las clases org.json.*
    // que vienen del framework Android son stubs que lanzan RuntimeException("Stub!").
    // Esta dependencia trae la implementación real para que UpdateManifestParserTest
    // corra sin instrumentación.
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
