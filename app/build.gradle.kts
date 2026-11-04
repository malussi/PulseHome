import java.util.Properties

// Datos del broker MQTT: se leen de local.properties, que NO se sube a GitHub.
// Si no están, la app usa el broker público de pruebas (sin usuario).
val propiedadesLocales = Properties().apply {
    val archivo = rootProject.file("local.properties")
    if (archivo.exists()) archivo.inputStream().use { load(it) }
}
if (!propiedadesLocales.containsKey("mqtt.host")) {
    logger.warn("AVISO: falta mqtt.host en local.properties. La app usará el broker público de pruebas, sin usuario ni clave.")
}
fun propiedad(nombre: String, porDefecto: String): String =
    propiedadesLocales.getProperty(nombre, porDefecto).trim()

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.example.pulsehome"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.pulsehome"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "MQTT_HOST", "\"${propiedad("mqtt.host", "broker.hivemq.com")}\"")
        buildConfigField("String", "MQTT_USUARIO", "\"${propiedad("mqtt.usuario", "")}\"")
        buildConfigField("String", "MQTT_CLAVE", "\"${propiedad("mqtt.clave", "")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    buildFeatures {
        buildConfig = true
    }
    packaging {
        resources {
            // Archivos repetidos dentro de la librería MQTT (Netty); sin esto la compilación falla.
            excludes += setOf("META-INF/INDEX.LIST", "META-INF/io.netty.versions.properties", "META-INF/DEPENDENCIES")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.cardview)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.material)
    implementation(libs.hivemq.mqtt.client)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}