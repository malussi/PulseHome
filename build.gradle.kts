// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    // Plugin de servicios de Google (Firebase), declarado como indica la consola de Firebase.
    id("com.google.gms.google-services") version "4.5.0" apply false
}
