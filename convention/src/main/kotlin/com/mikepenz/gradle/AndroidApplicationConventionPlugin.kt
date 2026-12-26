package com.mikepenz.gradle

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.mikepenz.gradle.utils.libs
import com.mikepenz.gradle.utils.readFlag
import com.mikepenz.gradle.utils.readLocalProperties
import com.mikepenz.gradle.utils.readPropertyOrElse
import com.mikepenz.gradle.utils.readSigningProperty
import com.mikepenz.gradle.utils.registerKeystoreFromBase64
import org.gradle.api.Plugin
import org.gradle.api.Project

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")

        val localProperties = readLocalProperties()
        applyKtlintIfEnabled(localProperties)
        constrainAndroidToolDependencies()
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
                var storeFileProp = readSigningProperty("storeFile", variant, localProperties) ?: ""
                // optionally the keystore itself, base64 encoded, so no keystore has to exist at rest
                val storeBase64Prop = readSigningProperty("storeBase64", variant, localProperties)
                if (!storeBase64Prop.isNullOrEmpty() && (storeFileProp.isEmpty() || !file(storeFileProp).exists())) {
                    storeFileProp = registerKeystoreFromBase64(variant, storeBase64Prop).path
                }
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

            if (signing) warnIfReleaseIsUnsigned()

            extension.packaging.resources.excludes.addAll(
                listOf("META-INF/licenses/**", "META-INF/AL2.0", "META-INF/LGPL2.1")
            )
        }
    }

    /**
     * Signing values are optional, so builds work without the secrets. Make it visible that the release build then has no
     * signature. Checked once the build script was evaluated, as it may configure signing itself.
     */
    private fun Project.warnIfReleaseIsUnsigned() {
        extensions.configure(ApplicationAndroidComponentsExtension::class.java) { components ->
            components.finalizeDsl { extension ->
                val release = extension.buildTypes.getByName("release")
                val signed = release.signingConfig?.storeFile != null ||
                    extension.productFlavors.any { it.signingConfig?.storeFile != null }
                if (!signed) {
                    logger.warn(
                        "w: '$path' has 'com.mikepenz.android.signing.enabled=true', but no keystore is configured for the " +
                            "release build in the `android` DSL. Unless it is signed " +
                            "otherwise, check the 'com.mikepenz.android.signing.*' values."
                    )
                }
            }
        }
    }

    private fun Project.requiredProperty(key: String): String =
        findProperty(key)?.toString() ?: throw IllegalStateException("Missing required property '$key' for the android application module '$path'. Please define it in the 'gradle.properties'.")
}
