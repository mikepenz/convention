package com.mikepenz.gradle

import com.mikepenz.gradle.utils.readFlag
import com.mikepenz.gradle.utils.readLocalProperties
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.configuration.BuildFeatures
import javax.inject.Inject

abstract class RootConventionPlugin : Plugin<Project> {
    @get:Inject
    protected abstract val buildFeatures: BuildFeatures

    override fun apply(target: Project) = with(target) {
        val localProperties = readLocalProperties()

        // Note: ABI validation (`com.mikepenz.binary-compatibility-validator.enabled`) is configured per module by the Kotlin
        // convention plugins, using Kotlin's built-in ABI validation.

        if (readFlag("com.mikepenz.version-catalog-update.enabled", false, localProperties)) {
            applyVersionCatalogUpdate()
        }

        if (readFlag("com.mikepenz.ktlint.enabled", false, localProperties)) {
            pluginManager.apply(KTLINT_PLUGIN_ID)
            // cross project configuration is not allowed with isolated projects, there only modules
            // using a convention plugin (see `applyKtlintIfEnabled`) are covered
            if (!buildFeatures.isolatedProjects.active.getOrElse(false)) {
                subprojects {
                    it.pluginManager.apply(KTLINT_PLUGIN_ID)
                }
            }
        }
    }
}
