package com.mikepenz.gradle.utils

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.logging.Logging
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Comma separated list of `.env` files (`~` is expanded, relative paths resolve against the root project), typically
 * set in a project's `local.properties` (or `gradle.properties`, project or global).
 *
 * Intended for secrets that are mounted by a secret manager (for example a 1Password Environment, which exposes the
 * `.env` as a named pipe) so they never have to be stored on disk. Files which do not exist are ignored, so the same
 * build keeps working on CI and on machines without the mount.
 */
internal const val ENV_FILES_PROPERTY = "com.mikepenz.env.files"

private const val ENV_FILES_CACHE_KEY = "com.mikepenz.convention.envFileValues"
private const val ENV_FILE_READ_TIMEOUT_SECONDS = 60L

/** Mounted files (named pipes) are not designed for concurrent readers, so reads are serialized JVM wide. */
private val readLock = Any()

/**
 * Reads the configured `.env` files.
 *
 * Implemented as [ValueSource] so Gradle re-evaluates it on every build: a configuration cache entry is only reused
 * if the values are unchanged (rotated secrets are picked up), and a failed read can never be cached.
 */
internal abstract class EnvFileValueSource : ValueSource<Map<String, String>, EnvFileValueSource.Params> {
    interface Params : ValueSourceParameters {
        val paths: ListProperty<String>
    }

    private val logger = Logging.getLogger(EnvFileValueSource::class.java)

    override fun obtain(): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        parameters.paths.get().forEach { path ->
            val file = File(path)
            if (file.exists()) {
                result.putAll(parseEnv(readWithTimeout(file)))
            } else {
                // not found is not an error (CI, other machines, mount disabled), but make it visible
                logger.warn(
                    "[convention] env file '$file' (from '$ENV_FILES_PROPERTY') was not found, " +
                        "values from it are not available. Check the path or enable the mount in your secret manager.",
                )
            }
        }
        return result
    }
}

/**
 * Values of the `.env` files configured via [ENV_FILES_PROPERTY]. Empty if none is configured or the files are absent.
 * Resolved at most once per project.
 *
 * Fails the build (with instructions) if a configured file exists but can not be read, as silently continuing would
 * produce builds with a wrong or missing signing configuration.
 */
internal fun Project.readEnvFileValues(): Map<String, String> {
    val extra = extensions.extraProperties
    if (extra.has(ENV_FILES_CACHE_KEY)) {
        @Suppress("UNCHECKED_CAST")
        return extra.get(ENV_FILES_CACHE_KEY) as Map<String, String>
    }

    // Resolved like every other convention property: `local.properties` first, then the project's `gradle.properties`
    // before the global `~/.gradle/gradle.properties`, so a project can override the location.
    // Relative paths are resolved against the root project directory.
    val home = System.getProperty("user.home")
    val rootDir = isolated.rootProject.projectDirectory.asFile
    val paths = readPropertyOrElse(ENV_FILES_PROPERTY, null).orEmpty()
        .split(',')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { if (it == "~" || it.startsWith("~/")) home + it.removePrefix("~") else it }
        .map { if (File(it).isAbsolute) it else File(rootDir, it).path }

    val values = if (paths.isEmpty()) {
        emptyMap()
    } else {
        providers.of(EnvFileValueSource::class.java) { spec -> spec.parameters.paths.set(paths) }.get()
    }
    extra.set(ENV_FILES_CACHE_KEY, values)
    return values
}

/**
 * Resolves a signing value in this order:
 * 1. Gradle / local properties (`com.mikepenz.android.signing.<field>[.<variant>]`), e.g. CI `-P` arguments
 * 2. process environment variable `ANDROID_SIGNING_[<VARIANT>_]<FIELD>` (e.g. a CI step level `env:`)
 * 3. configured `.env` files ([ENV_FILES_PROPERTY]), same key as the environment variable
 */
internal fun Project.readSigningProperty(
    field: String,
    variant: String?,
    localProperties: java.util.Properties?,
): String? {
    val suffix = variant?.let { ".$it" } ?: ""
    readPropertyOrElse("com.mikepenz.android.signing.$field$suffix", null, localProperties)
        ?.takeIf { it.isNotEmpty() }?.let { return it }

    val envName = buildString {
        append("ANDROID_SIGNING_")
        variant?.let { append(it.uppercase()).append('_') }
        append(field.replace(Regex("([a-z])([A-Z])"), "$1_$2").uppercase())
    }
    providers.environmentVariable(envName).orNull?.takeIf { it.isNotEmpty() }?.let { return it }
    return readEnvFileValues()[envName]?.takeIf { it.isNotEmpty() }
}

/**
 * Reads the file through a short lived `cat` process.
 *
 * Mounted secret files are named pipes, which Gradle's tracked file APIs reject ("Unsupported file type"); a
 * subprocess is also not tracked as a build input (the surrounding [ValueSource] takes care of change detection), and
 * can be killed if the secret manager never answers (locked / approval pending).
 */
private fun readWithTimeout(file: File): String = synchronized(readLock) {
    val process = ProcessBuilder("cat", file.path).start()
    val output = AtomicReference<ByteArray>()
    val reader = Thread({ output.set(process.inputStream.readBytes()) }, "convention-env-file-reader").apply {
        isDaemon = true
        start()
    }
    reader.join(TimeUnit.SECONDS.toMillis(ENV_FILE_READ_TIMEOUT_SECONDS))
    if (reader.isAlive) {
        process.destroyForcibly()
        throw GradleException(
            "The env file '$file' exists but could not be read within ${ENV_FILE_READ_TIMEOUT_SECONDS}s.\n" +
                "  -> Unlock your secret manager (e.g. 1Password) and approve the access prompt, then sync / build again.\n" +
                "  -> If you no longer use this mount, disable it or remove it from '$ENV_FILES_PROPERTY'.\n" +
                "Failing on purpose: continuing would build with a wrong or missing signing configuration.",
        )
    }
    val exitCode = process.waitFor()
    if (exitCode != 0) {
        val error = process.errorStream.readBytes().toString(Charsets.UTF_8).trim()
        throw GradleException("The env file '$file' could not be read (exit code $exitCode): $error")
    }
    String(output.get() ?: ByteArray(0), Charsets.UTF_8)
}

/** Parses `KEY=VALUE` lines. Supports comments, an optional `export ` prefix and single / double quoted values. */
internal fun parseEnv(text: String): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    text.lineSequence().forEach { raw ->
        val line = raw.trim().removePrefix("export ").trim()
        if (line.isEmpty() || line.startsWith("#")) return@forEach
        val idx = line.indexOf('=')
        if (idx <= 0) return@forEach
        val key = line.substring(0, idx).trim()
        var value = line.substring(idx + 1).trim()
        if (value.length >= 2 && ((value.startsWith('"') && value.endsWith('"')) || (value.startsWith('\'') && value.endsWith('\'')))) {
            value = value.substring(1, value.length - 1)
        }
        result[key] = value
    }
    return result
}
