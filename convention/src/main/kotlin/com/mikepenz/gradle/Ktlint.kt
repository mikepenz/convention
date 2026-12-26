package com.mikepenz.gradle

import com.mikepenz.gradle.utils.readFlag
import com.mikepenz.gradle.utils.readLocalProperties
import org.gradle.api.Project
import java.util.Properties

internal const val KTLINT_PLUGIN_ID = "org.jlleitschuh.gradle.ktlint"

/**
 * Applies ktlint to this project if `com.mikepenz.ktlint.enabled=true`.
 *
 * Called by every module level convention plugin, as the root plugin can't configure subprojects with isolated projects.
 */
internal fun Project.applyKtlintIfEnabled(localProperties: Properties? = readLocalProperties()) {
    if (readFlag("com.mikepenz.ktlint.enabled", false, localProperties)) {
        pluginManager.apply(KTLINT_PLUGIN_ID)
    }
}
