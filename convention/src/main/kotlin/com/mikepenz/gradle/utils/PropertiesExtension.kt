package com.mikepenz.gradle.utils

import org.gradle.api.Project
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

private const val LOCAL_PROPERTIES_CACHE_KEY = "com.mikepenz.convention.localProperties"

/**
 * Reads the root `local.properties` (if it exists).
 *
 * The file is loaded at most once per project and cached as an extra property, and it is resolved via the isolated
 * root project view, so it does not access another project's mutable state (isolated projects compatible).
 */
internal fun Project.readLocalProperties(): Properties? {
    val extra = extensions.extraProperties
    if (extra.has(LOCAL_PROPERTIES_CACHE_KEY)) {
        return extra.get(LOCAL_PROPERTIES_CACHE_KEY) as? Properties
    }
    val file = isolated.rootProject.projectDirectory.file("local.properties").asFile
    val properties = if (file.exists()) Properties().apply { file.inputStream().use { load(it) } } else null
    extra.set(LOCAL_PROPERTIES_CACHE_KEY, properties)
    return properties
}

/**
 * reads from local.properties, otherwise falls back to project based properties
 */
fun Project.readPropertyOrElse(
    key: String,
    default: String? = null,
    localProperties: Properties? = readLocalProperties(),
): String? {
    val property = localProperties?.getProperty(key, null)
    return property ?: findProperty(key)?.toString() ?: default
}

/** Reads a boolean convention flag from local.properties or project properties. */
internal fun Project.readFlag(
    key: String,
    default: Boolean,
    localProperties: Properties? = readLocalProperties(),
): Boolean = readPropertyOrElse(key, default.toString(), localProperties).toBoolean()

/** JVM target / Java language level to compile for. */
internal fun Project.javaVersion(localProperties: Properties? = readLocalProperties()): Int =
    readPropertyOrElse("com.mikepenz.java.version", "17", localProperties)!!.toInt()

/** `minSdk` for Android modules, defaults to the `minSdk` version of the `baseLibs` version catalog. */
internal fun Project.minSdkVersion(localProperties: Properties? = readLocalProperties()): Int =
    readPropertyOrElse("com.mikepenz.android.minSdk", libs.findVersion("minSdk").get().requiredVersion, localProperties)!!.toInt()

private val compatPatrouilleWarnings = ConcurrentHashMap.newKeySet<String>()

/**
 * Whether tapmoc (https://github.com/GradleUp/tapmoc) should be used to configure Java / Kotlin compatibility.
 *
 * Supports the deprecated `com.mikepenz.compatPatrouille.enabled` key as fallback.
 */
internal fun Project.tapmocEnabled(localProperties: Properties? = readLocalProperties()): Boolean {
    val legacy = readPropertyOrElse("com.mikepenz.compatPatrouille.enabled", null, localProperties)
    if (legacy != null && compatPatrouilleWarnings.add(isolated.rootProject.projectDirectory.asFile.absolutePath)) {
        logger.warn("w: 'com.mikepenz.compatPatrouille.enabled' is deprecated and will be removed in a future version. Use 'com.mikepenz.tapmoc.enabled' instead.")
    }
    return readPropertyOrElse("com.mikepenz.tapmoc.enabled", legacy ?: "true", localProperties).toBoolean()
}
