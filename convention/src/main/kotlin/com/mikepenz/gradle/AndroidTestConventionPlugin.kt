package com.mikepenz.gradle

import com.android.build.api.dsl.TestExtension
import com.mikepenz.gradle.utils.libs
import com.mikepenz.gradle.utils.readLocalProperties
import org.gradle.api.Plugin
import org.gradle.api.Project

class AndroidTestConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.test")

        val localProperties = readLocalProperties()
        applyKtlintIfEnabled(localProperties)
        constrainAndroidToolDependencies()
        extensions.configure(TestExtension::class.java) { extension ->
            configureAndroidCommon(extension, localProperties)

            extension.defaultConfig.targetSdk = libs.findVersion("targetSdk").get().requiredVersion.toInt()

            // com.android.test only has 'debug' by default, 'release' may be added later by the module
            extension.buildTypes.named { it == "release" }.configureEach { buildType ->
                buildType.isMinifyEnabled = false
                configureProguardFiles(extension, buildType)
            }
        }
    }
}
