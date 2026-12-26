package com.mikepenz.gradle.utils

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.util.Base64

/**
 * Writes a base64 encoded keystore (provided via properties, the environment or a mounted `.env`, see
 * [readSigningProperty]) to a file right before it is needed, so no keystore has to exist at rest.
 *
 * This is a task (not configuration time code) so the file also exists when the configuration cache is reused
 * or after `clean`. It always runs, and the file is deleted again when the build finishes ([KeystoreCleanupService]).
 * The base64 value is intentionally not a tracked task input and is never logged.
 */
@DisableCachingByDefault(because = "Writes a signing keystore, which must never be stored in the build cache")
abstract class MaterializeSigningKeystoreTask : DefaultTask() {
    @get:Internal
    abstract val storeBase64: Property<String>

    @get:OutputFile
    abstract val keystore: RegularFileProperty

    @get:Internal
    abstract val cleanup: Property<KeystoreCleanupService>

    init {
        description = "Writes the signing keystore provided as base64 to the build directory (deleted when the build ends)."
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun materialize() {
        cleanup.get() // instantiates the build service, which deletes the file when the build ends
        val target = keystore.get().asFile
        target.parentFile.mkdirs()
        target.writeBytes(Base64.getMimeDecoder().decode(storeBase64.get().trim()))
        // keep the decoded keystore private to the current user
        target.setReadable(false, false)
        target.setWritable(false, false)
        target.setReadable(true, true)
        target.setWritable(true, true)
    }
}

/** Deletes the decoded keystore when the build ends. */
abstract class KeystoreCleanupService : BuildService<KeystoreCleanupService.Params>, AutoCloseable {
    interface Params : BuildServiceParameters {
        val file: RegularFileProperty
    }

    override fun close() {
        parameters.file.orNull?.asFile?.delete()
    }
}

/**
 * Registers the task which decodes [base64] to `build/signing/<variant>.keystore` and makes the signing related tasks
 * (`signingReport`, AGP's `validateSigning*`) depend on it. Returns the file to use as the `storeFile`.
 */
internal fun Project.registerKeystoreFromBase64(variant: String?, base64: String): File {
    val name = variant ?: "default"
    val target = layout.buildDirectory.file("signing/$name.keystore")

    val cleanup = gradle.sharedServices.registerIfAbsent(
        "conventionSigningKeystoreCleanup:$path:$name",
        KeystoreCleanupService::class.java,
    ) { it.parameters.file.set(target) }

    val materialize = tasks.register(
        "materializeSigningKeystore" + name.replaceFirstChar { it.uppercase() },
        MaterializeSigningKeystoreTask::class.java,
    ) {
        it.storeBase64.set(base64)
        it.keystore.set(target)
        it.cleanup.set(cleanup)
        it.usesService(cleanup)
    }

    tasks.configureEach { task ->
        if (task.name == "signingReport" || task.name.startsWith("validateSigning")) task.dependsOn(materialize)
    }
    return target.get().asFile
}
