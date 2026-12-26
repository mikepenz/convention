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

            // rules consumers of the library need, packaged into the AAR (in contrast to `proguard-rules.pro`,
            // which only applies when minifying the library itself)
            if (file("consumer-rules.pro").exists()) {
                extension.defaultConfig.consumerProguardFiles("consumer-rules.pro")
            }

            extension.buildTypes.named("release") { buildType ->
                buildType.isMinifyEnabled = false
                configureProguardFiles(extension, buildType)
            }
        }
    }
}
