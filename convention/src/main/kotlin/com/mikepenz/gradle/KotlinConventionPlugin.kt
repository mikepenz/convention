package com.mikepenz.gradle

import com.mikepenz.gradle.utils.readLocalProperties
import com.mikepenz.gradle.utils.readPropertyOrElse
import com.mikepenz.gradle.utils.tapmocEnabled
import org.gradle.api.Plugin
import org.gradle.api.Project

class KotlinConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        val localProperties = readLocalProperties()
        applyKtlintIfEnabled(localProperties)
        constrainAndroidToolDependencies()

        when (val variant = readPropertyOrElse("com.mikepenz.kotlin.variant", "android", localProperties).toString()) {
            // the multiplatform setup is fully handled by the multiplatform convention plugin
            "multiplatform" -> pluginManager.apply(KotlinMultiplatformConventionPlugin::class.java)
            else -> {
                // AGP 9+ ships built-in Kotlin support, applying `org.jetbrains.kotlin.android` is no longer allowed.
                // For the `android` variant Kotlin is provided by the Android plugin (e.g. `com.mikepenz.convention.android-library`).
                if (variant != "android") {
                    pluginManager.apply("org.jetbrains.kotlin.$variant")
                }

                // Configure Java to use our chosen language level. Kotlin will automatically pick this up
                if (!tapmocEnabled(localProperties)) configureJava(localProperties = localProperties)
                configureKotlin(localProperties = localProperties)
            }
        }
    }
}
