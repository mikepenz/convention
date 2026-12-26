package com.mikepenz.gradle

import org.gradle.api.Project

/** Fixes [GHSA-9pwp-9qqc-pr26](https://github.com/advisories/GHSA-9pwp-9qqc-pr26), keep in sync with the version catalog. */
private const val BOUNCY_CASTLE_VERSION = "1.86"

private val BOUNCY_CASTLE = listOf("bcpkix", "bcprov", "bcutil").map { "org.bouncycastle:$it-jdk18on:$BOUNCY_CASTLE_VERSION" }

/**
 * Raises the BouncyCastle version of the Android build tools resolved per project, which the constraints of the plugin's
 * dependencies don't reach: AGP's lint tool, and Paparazzi on the unit test classpath. Called by every module level
 * convention plugin.
 */
internal fun Project.constrainAndroidToolDependencies() {
    constrain("androidLintTool")
    pluginManager.withPlugin("app.cash.paparazzi") { constrain("testImplementation") }
}

/** Lazy, as the configuration may not exist yet. */
private fun Project.constrain(configurationName: String) {
    configurations.matching { it.name == configurationName }.configureEach { configuration ->
        BOUNCY_CASTLE.forEach { configuration.dependencyConstraints.add(dependencies.constraints.create(it)) }
    }
}
