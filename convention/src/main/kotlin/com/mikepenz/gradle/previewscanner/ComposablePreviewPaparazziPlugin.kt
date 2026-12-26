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

        addTestDependencies(project)
        project.constrainAndroidToolDependencies()
    }

    /**
     * The scanner and JUnit are only needed by the generated tests. Added as `implementation` they would end up in the
     * application, respectively in the published dependencies of a library.
     */
    private fun addTestDependencies(project: Project) {
        fun add(configuration: String) {
            project.dependencies.add(configuration, project.libs.findLibrary("composablePreviewScanner").get())
            project.dependencies.add(configuration, project.libs.findLibrary("junit").get())
        }
        listOf("com.android.application", "com.android.library", "com.android.dynamic-feature").forEach { id ->
            project.pluginManager.withPlugin(id) { add("testImplementation") }
        }
        // tests are generated into `src/test/kotlin`, which no source set of a KMP module compiles
        project.pluginManager.withPlugin("com.android.kotlin.multiplatform.library") {
            throw IllegalStateException(
                "'com.mikepenz.convention.composable-preview-scanner.paparazzi-plugin' does not support Kotlin Multiplatform " +
                    "modules ('${project.path}'). Apply it to an Android application or library module."
            )
        }
    }
}
