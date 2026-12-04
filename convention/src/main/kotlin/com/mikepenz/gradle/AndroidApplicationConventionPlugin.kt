package com.mikepenz.gradle

import com.android.build.api.dsl.ApplicationExtension
import com.mikepenz.gradle.utils.libs
import com.mikepenz.gradle.utils.readFlag
import com.mikepenz.gradle.utils.readLocalProperties
import com.mikepenz.gradle.utils.readPropertyOrElse
import com.mikepenz.gradle.utils.readSigningProperty
import org.gradle.api.Plugin
import org.gradle.api.Project

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")

        val localProperties = readLocalProperties()
        val compose = readFlag("com.mikepenz.compose.enabled", true, localProperties)
        if (compose) {
            // Since Kotlin 2.0 the Compose compiler Gradle plugin is required when compose is enabled
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        }

        extensions.configure(ApplicationExtension::class.java) { extension ->
            configureAndroidCommon(extension, localProperties)

            extension.defaultConfig.apply {
                targetSdk = libs.findVersion("targetSdk").get().requiredVersion.toInt()
                versionCode = requiredProperty("VERSION_CODE").toInt()
                versionName = requiredProperty("VERSION_NAME")
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }

            extension.buildFeatures.compose = compose

            val signing = readFlag("com.mikepenz.android.signing.enabled", false, localProperties)
            if (signing) {
                // values resolve from properties (CI `-P`), the environment (CI step `env:`) or the `.env` files configured via `com.mikepenz.env.files`
                val variant = readPropertyOrElse("com.mikepenz.android.signing.variant", null, localProperties)
                val storeFileProp = readSigningProperty("storeFile", variant, localProperties) ?: ""
                val storePasswordProp = readSigningProperty("storePassword", variant, localProperties) ?: ""
                val keyAliasProp = readSigningProperty("keyAlias", variant, localProperties) ?: ""
                val keyPasswordProp = readSigningProperty("keyPassword", variant, localProperties) ?: ""

                if (storeFileProp.isNotEmpty()) {
                    extension.signingConfigs.apply {
                        getByName("debug") { config ->
                            config.storeFile = file(storeFileProp)
                            config.storePassword = storePasswordProp
                            config.keyAlias = keyAliasProp
                            config.keyPassword = keyPasswordProp
                        }
                        create("release") { config ->
                            config.storeFile = file(storeFileProp)
                            config.storePassword = storePasswordProp
                            config.keyAlias = keyAliasProp
                            config.keyPassword = keyPasswordProp
                        }
                    }
                }
            }

            extension.buildTypes.apply {
                getByName("debug") { buildType ->
                    buildType.signingConfig = extension.signingConfigs.findByName("debug")
                }

                getByName("release") { buildType ->
                    buildType.signingConfig = extension.signingConfigs.findByName("release")
                    buildType.isMinifyEnabled = true
                    buildType.isShrinkResources = true
                    configureProguardFiles(extension, buildType)
                }
            }

            extension.packaging.resources.excludes.addAll(
                listOf("META-INF/licenses/**", "META-INF/AL2.0", "META-INF/LGPL2.1")
            )
        }
    }

    private fun Project.requiredProperty(key: String): String =
        findProperty(key)?.toString() ?: throw IllegalStateException("Missing required property '$key' for the android application module '$path'. Please define it in the 'gradle.properties'.")
}
