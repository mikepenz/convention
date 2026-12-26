package com.mikepenz.gradle

import com.gradleup.tapmoc.TapmocExtension
import com.mikepenz.gradle.utils.javaVersion
import com.mikepenz.gradle.utils.readFlag
import com.mikepenz.gradle.utils.readLocalProperties
import com.mikepenz.gradle.utils.readPropertyOrElse
import com.mikepenz.gradle.utils.tapmocEnabled
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.plugins.UnknownPluginException
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.HasConfigurableKotlinCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.plugin.KotlinBasePlugin
import org.jetbrains.kotlin.gradle.plugin.KotlinPublicationFormat
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import java.util.Properties

/** Default Kotlin compatibility level. Libraries are compiled with the latest Kotlin, but stay consumable by projects on this version. */
private const val DEFAULT_KOTLIN_COMPAT_VERSION = "2.4.0"

/** Oldest language version still accepted by the Kotlin compiler in use (2.0 and 2.1 are rejected as of Kotlin 2.5). */
private val MIN_KOTLIN_COMPAT_VERSION = KotlinVersion.KOTLIN_2_2

/** Plugin ids which provide the `kotlin` extension. The Android ones do so with AGP's built-in Kotlin support. */
private val KOTLIN_PLUGIN_IDS = listOf(
    "org.jetbrains.kotlin.multiplatform",
    "org.jetbrains.kotlin.jvm",
    "org.jetbrains.kotlin.android",
    "com.android.application",
    "com.android.library",
    "com.android.test",
    "com.android.dynamic-feature",
)

fun Project.configureKotlin(
    localProperties: Properties? = readLocalProperties(),
) {
    val warningsAsErrors = readFlag("com.mikepenz.kotlin.warningsAsErrors.enabled", true, localProperties)
    val tapmoc = tapmocEnabled(localProperties)
    val javaVersion = javaVersion(localProperties)
    val kotlinVersion = readPropertyOrElse("com.mikepenz.kotlin.version", DEFAULT_KOTLIN_COMPAT_VERSION, localProperties)!!

    // must run before any `KotlinVersion` parsing, as an older Kotlin Gradle plugin does not know newer versions
    verifyKotlinPluginVersion(kotlinVersion)

    // `KotlinVersion` only accepts `major.minor` (e.g. `2.4`), while the property may contain a patch version (e.g. `2.4.0`)
    val compatLevel = KotlinVersion.fromVersion(kotlinVersion.majorMinor())
    require(compatLevel >= MIN_KOTLIN_COMPAT_VERSION) {
        "'com.mikepenz.kotlin.version=$kotlinVersion' is no longer supported by the Kotlin compiler. Please use ${MIN_KOTLIN_COMPAT_VERSION.version} or newer."
    }

    // Kotlin 2.5 deprecates older language versions (e.g. 2.2). Targeting an older version is intentional,
    // so suppress the version warnings, which would otherwise fail the build with `allWarningsAsErrors`.
    val suppressVersionWarnings = compatLevel < KotlinVersion.DEFAULT

    tasks.withType(KotlinCompilationTask::class.java).configureEach {
        it.compilerOptions {
            if (suppressVersionWarnings) {
                freeCompilerArgs.add("-Xsuppress-version-warnings")
            }

            if (!tapmoc) {
                if (this is KotlinJvmCompilerOptions) {
                    jvmTarget.set(JvmTarget.fromTarget("$javaVersion"))
                }
                languageVersion.set(compatLevel)
                apiVersion.set(compatLevel)
            }
        }
    }

    if (tapmoc) {
        try {
            pluginManager.apply("com.gradleup.tapmoc")
        } catch (e: UnknownPluginException) {
            throw IllegalStateException(
                "The tapmoc plugin is not on the build classpath of '$path'. Declare it in the root project, " +
                        "e.g. `alias(baseLibs.plugins.tapmoc) apply false`, or disable it via 'com.mikepenz.tapmoc.enabled=false'.",
                e
            )
        }
        tapmoc {
            java(javaVersion)
            // tapmoc requires a full `X.Y.Z` version
            kotlin(kotlinVersion.split('.').let { if (it.size == 2) "$kotlinVersion.0" else kotlinVersion })
        }
    }

    withKotlinExtension {
        // a default on the extension, which all compilations inherit, so modules can still override it on the
        // extension, target, compilation or task level
        (this as? HasConfigurableKotlinCompilerOptions<*>)?.compilerOptions?.allWarningsAsErrors?.convention(warningsAsErrors)
        configureAbiValidation(this, localProperties)
    }
}

/**
 * Fails fast with an actionable message if the Kotlin Gradle plugin in use is older than the Kotlin compatibility level.
 *
 * This happens if no Kotlin plugin is declared in the root project of an Android-only project, as AGP then falls back
 * to its own (older) Kotlin Gradle plugin dependency.
 */
private fun Project.verifyKotlinPluginVersion(kotlinVersion: String) {
    val kgpVersion = getKotlinPluginVersion()
    // compare `major.minor` numerically (avoids `KotlinVersion`, which only knows the versions of the KGP in use)
    fun String.level() = majorMinor().split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }.let { it[0] * 1000 + it.getOrElse(1) { 0 } }
    if (kgpVersion.level() < kotlinVersion.level()) {
        throw IllegalStateException(
            "The Kotlin Gradle plugin version ($kgpVersion) is older than the Kotlin compatibility version ($kotlinVersion) of '$path'. " +
                    "Declare the Kotlin Gradle plugin in the root project, e.g. `alias(baseLibs.plugins.kotlinJvm) apply false`, " +
                    "or lower 'com.mikepenz.kotlin.version'."
        )
    }
}

/**
 * Configures Kotlin's built-in ABI validation (replaces the `org.jetbrains.kotlinx.binary-compatibility-validator` plugin).
 *
 * Enabled via `com.mikepenz.binary-compatibility-validator.enabled=true`, and can be disabled per module by setting it to `false`
 * in the module's `gradle.properties`. Modules with `app` as a word in their name (e.g. `app`, `app-test`) are skipped, as are Android-only modules
 * (not supported for AGP built-in Kotlin as of Kotlin 2.5.0).
 *
 * Tasks: `checkKotlinAbi` (part of `check`) and `updateKotlinAbi`. Reference dumps are stored in `api/`, compatible with the
 * dumps of the binary-compatibility-validator plugin.
 */
@OptIn(ExperimentalAbiValidation::class)
private fun Project.configureAbiValidation(extension: KotlinBaseExtension, localProperties: Properties?) {
    val enabled = readFlag("com.mikepenz.binary-compatibility-validator.enabled", false, localProperties)
    if (!enabled || isAppModuleName(name)) return
    if (extension is KotlinAndroidProjectExtension) {
        // As of Kotlin 2.5.0 the built-in ABI validation does not pick up the compilations of AGP's built-in Kotlin support
        logger.info("i: Kotlin ABI validation is not supported for Android-only (built-in Kotlin) module '$path', skipping.")
        return
    }

    // calling `abiValidation()` enables the validation (Kotlin 2.5+)
    extension.abiValidation()
}

/**
 * Opt-in to the (experimental) Kotlin 2.5 `.kar` publication format for multiplatform libraries.
 * All non JVM / Android platform artifacts are published as a single Kotlin Archive, reducing publication size and file count.
 *
 * Configured via `com.mikepenz.kotlin.publicationFormat` (e.g. `KOTLIN_ARCHIVE`). If not set, KGP defaults apply
 * (which also respects the global `kotlin.publicationFormat` Gradle property).
 *
 * Note: `.kar` publications can only be consumed by Kotlin Multiplatform projects using Kotlin 2.5 or newer.
 */
@OptIn(ExperimentalKotlinGradlePluginApi::class)
fun Project.configurePublicationFormat(
    localProperties: Properties? = readLocalProperties(),
) {
    val publicationFormat = readPropertyOrElse("com.mikepenz.kotlin.publicationFormat", null, localProperties)?.trim()?.takeIf { it.isNotEmpty() } ?: return
    val format = KotlinPublicationFormat.entries.firstOrNull { it.name.equals(publicationFormat, ignoreCase = true) }
        ?: throw IllegalArgumentException("Unsupported 'com.mikepenz.kotlin.publicationFormat' value '$publicationFormat'. Supported: ${KotlinPublicationFormat.entries.joinToString()}")

    val kotlinVersion = readPropertyOrElse("com.mikepenz.kotlin.version", DEFAULT_KOTLIN_COMPAT_VERSION, localProperties)!!
    if (format == KotlinPublicationFormat.KOTLIN_ARCHIVE && KotlinVersion.fromVersion(kotlinVersion.majorMinor()) < KotlinVersion.KOTLIN_2_5) {
        logger.warn(
            "w: '$path' publishes in the '.kar' format, which can only be consumed by Kotlin Multiplatform projects using Kotlin 2.5+, " +
                    "while 'com.mikepenz.kotlin.version' is $kotlinVersion."
        )
    }

    extensions.configure(KotlinMultiplatformExtension::class.java) {
        it.publishing { publishing ->
            publishing.publicationFormat.set(format)
        }
    }
}

fun Project.configureJava(localProperties: Properties?) {
    extensions.findByType(JavaPluginExtension::class.java)?.toolchain {
        it.languageVersion.set(JavaLanguageVersion.of(javaVersion(localProperties)))
    }
}

/** Runs [action] once the `kotlin` extension is available (independent of the order the plugins are applied in). */
private fun Project.withKotlinExtension(action: KotlinBaseExtension.() -> Unit) {
    var configured = false
    val configure = {
        val extension = extensions.findByName("kotlin") as? KotlinBaseExtension
        if (!configured && extension != null) {
            configured = true
            extension.action()
        }
    }
    KOTLIN_PLUGIN_IDS.forEach { id -> pluginManager.withPlugin(id) { configure() } }
    // AGP 9+ built-in Kotlin applies the Kotlin base plugin without a plugin id. It may do so before the extension exists,
    // which the Android plugin ids above cover
    plugins.withType(KotlinBasePlugin::class.java).configureEach { configure() }
}

/** `app`, `app-test`, `sample_app`, ... but not names which merely contain the letters, such as `mapper` or `wrapper`. */
private fun isAppModuleName(name: String): Boolean = name.split('-', '_').any { it == "app" || it == "apps" }

private fun String.majorMinor(): String = split('.').take(2).joinToString(".")

internal fun Project.tapmoc(action: TapmocExtension.() -> Unit) = extensions.configure(TapmocExtension::class.java, action)
