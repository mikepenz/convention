package com.mikepenz.gradle

import com.android.build.api.dsl.LibraryExtension
import com.mikepenz.gradle.utils.readLocalProperties
import org.gradle.api.Plugin
import org.gradle.api.Project

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")

        val localProperties = readLocalProperties()
        applyKtlintIfEnabled(localProperties)
        constrainAndroidToolDependencies()
        extensions.configure(LibraryExtension::class.java) { extension ->
            configureAndroidCommon(extension, localProperties)

            extension.buildTypes.named("release") { buildType ->
                buildType.isMinifyEnabled = false
                configureProguardFiles(extension, buildType)
            }
        }
    }
}
