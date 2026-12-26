package com.mikepenz.gradle.previewscanner

import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

internal fun setupGenerateComposablePreviewPaparazziTestsTask(
    project: Project,
    extension: ComposablePreviewPaparazziExtension,
) {
    val generateTestsTask = project.tasks.register(
        "generateComposablePreviewPaparazziTests",
        GenerateComposablePreviewPaparazziTestsTask::class.java
    ) { task ->
        task.group = "verification"
        task.description = "Generates Paparazzi test files for screenshot testing Composable Previews"

        // only runs if enabled via the extension (evaluated lazily at execution time, no `afterEvaluate` needed)
        val enabled = extension.enable
        task.onlyIf("composablePreviewPaparazzi.enable is set") { enabled.get() }

        // Generated in src/test/kotlin (instead of the build directory), so the generated tests are kept in version control
        task.outputDir.set(project.layout.projectDirectory.dir("src/test/kotlin"))
        task.scanPackageTrees.set(extension.packages)
        task.includePrivatePreviews.set(extension.includePrivatePreviews)
        task.testClassName.set(extension.testClassName)
        task.testPackageName.set(extension.testPackageName)
    }

    // The generation task declares no outputs (see its documentation), so tools reading the test sources
    // (ktlint, Android lint) need an explicit ordering to see the up to date file.
    project.tasks.configureEach { task ->
        if (task.name.contains("lint", ignoreCase = true)) {
            task.mustRunAfter(generateTestsTask)
        }
    }

    // Make the (unit) test compilations and test tasks run after the generation task
    project.tasks.withType(KotlinCompilationTask::class.java).configureEach { compileTask ->
        if (compileTask.name.contains("Test", ignoreCase = true)) {
            compileTask.dependsOn(generateTestsTask)
        }
    }
    project.tasks.withType(Test::class.java).configureEach { testTask ->
        testTask.dependsOn(generateTestsTask)
    }
}
