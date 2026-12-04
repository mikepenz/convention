package com.mikepenz.gradle

import com.mikepenz.gradle.utils.readFlag
import com.mikepenz.gradle.utils.readLocalProperties
import org.gradle.api.Plugin
import org.gradle.api.Project

class RootConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        val localProperties = readLocalProperties()

        // Note: ABI validation (`com.mikepenz.binary-compatibility-validator.enabled`) is configured per module by the Kotlin
        // convention plugins, using Kotlin's built-in ABI validation.

        if (readFlag("com.mikepenz.version-catalog-update.enabled", false, localProperties)) {
            applyVersionCatalogUpdate()
        }

        if (readFlag("com.mikepenz.ktlint.enabled", false, localProperties)) {
            pluginManager.apply("org.jlleitschuh.gradle.ktlint")
            subprojects {
                it.pluginManager.apply("org.jlleitschuh.gradle.ktlint")
            }
        }
    }
}
