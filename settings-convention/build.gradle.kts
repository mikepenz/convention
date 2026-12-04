plugins {
    id("org.jetbrains.kotlin.jvm")
    id("java-gradle-plugin")
    id("com.vanniktech.maven.publish")
}

gradlePlugin {
    plugins {
        register("settings") {
            id = "com.mikepenz.convention.settings"
            implementationClass = "com.mikepenz.gradle.SettingsConventionPlugin"
        }
    }
}

