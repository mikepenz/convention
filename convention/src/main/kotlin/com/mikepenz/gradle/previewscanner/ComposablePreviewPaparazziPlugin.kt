package com.mikepenz.gradle.previewscanner

import com.mikepenz.gradle.constrainAndroidToolDependencies
import com.mikepenz.gradle.utils.libs
import org.gradle.api.Plugin
import org.gradle.api.Project

class ComposablePreviewPaparazziPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        project.pluginManager.apply(project.libs.findPlugin("paparazzi").get().get().pluginId)

        val extension = project.extensions.create(
            "composablePreviewPaparazzi",
            ComposablePreviewPaparazziExtension::class.java,
            project.objects
        )

        // Set default values
        extension.enable.convention(false)
        extension.packages.convention(emptyList())
        extension.includePrivatePreviews.convention(false)
        extension.testClassName.convention("GeneratedComposablePreviewPaparazziTests")
        extension.testPackageName.convention("generated.paparazzi.tests")

        setupGenerateComposablePreviewPaparazziTestsTask(project, extension)
        project.constrainAndroidToolDependencies()

        project.dependencies.apply {
            add("implementation", project.libs.findLibrary("composablePreviewScanner").get())
            add("implementation", project.libs.findLibrary("junit").get())
        }
    }
}
