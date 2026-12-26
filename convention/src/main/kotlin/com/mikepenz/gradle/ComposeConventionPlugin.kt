package com.mikepenz.gradle

import com.mikepenz.gradle.utils.readFlag
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

class ComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.compose")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        applyKtlintIfEnabled()
        constrainAndroidToolDependencies()
        configureCompose()
    }
}

/**
 * Compose compiler reports and metrics are opt-in via `com.mikepenz.compose.reports.enabled=true`, as they slow down compilation.
 * They are written to `build/compose_compiler`.
 */
internal fun Project.configureCompose() {
    if (!readFlag("com.mikepenz.compose.reports.enabled", false)) return

    extensions.configure(ComposeCompilerGradlePluginExtension::class.java) {
        it.reportsDestination.set(layout.buildDirectory.dir("compose_compiler"))
        it.metricsDestination.set(layout.buildDirectory.dir("compose_compiler"))
    }
}
