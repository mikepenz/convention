package com.mikepenz.gradle

import com.mikepenz.gradle.utils.readFlag
import com.mikepenz.gradle.utils.readLocalProperties
import com.vanniktech.maven.publish.AndroidSingleVariantLibrary
import com.vanniktech.maven.publish.DeploymentValidation
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinMultiplatform
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import com.vanniktech.maven.publish.Platform
import com.vanniktech.maven.publish.SourcesJar
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.publish.PublishingExtension
import org.jetbrains.dokka.gradle.DokkaExtension

private const val DOKKA_JAVADOC_TASK = "dokkaGeneratePublicationHtml"

class PublishingConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.vanniktech.maven.publish")
        pluginManager.apply("org.jetbrains.dokka")
        applyKtlintIfEnabled()
        constrainAndroidToolDependencies()

        configureDocumentation()
        configurePublishing()
    }
}

fun Project.configureDocumentation() {
    extensions.configure(DokkaExtension::class.java) {
        it.dokkaSourceSets.configureEach { sourceSet ->
            sourceSet.enableAndroidDocumentationLink.set(true)
        }
    }
}

fun Project.configurePublishing() {
    val localProperties = readLocalProperties()
    val mavenPublishing = extensions.getByType(MavenPublishBaseExtension::class.java)

    // configure the platform lazily, so it does not matter in which order the plugins are applied
    var platformConfigured = false
    fun configurePlatform(platform: Platform) {
        if (!platformConfigured) {
            platformConfigured = true
            mavenPublishing.configure(platform)
        }
    }
    pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
        configurePlatform(KotlinMultiplatform(javadocJar = JavadocJar.Dokka(DOKKA_JAVADOC_TASK), sourcesJar = SourcesJar.Sources()))
    }
    pluginManager.withPlugin("com.android.library") {
        // `com.android.library` together with KMP is not supported (AGP 9+), KMP projects use `com.android.kotlin.multiplatform.library`
        configurePlatform(AndroidSingleVariantLibrary(javadocJar = JavadocJar.Dokka(DOKKA_JAVADOC_TASK), sourcesJar = SourcesJar.Sources()))
    }

    val automaticRelease = readFlag("com.mikepenz.publishing.autorelease", true, localProperties)
    val validateDeployment = readFlag("com.mikepenz.publishing.validate", false, localProperties)
    mavenPublishing.publishToMavenCentral(
        automaticRelease = automaticRelease,
        validateDeployment = if (validateDeployment) DeploymentValidation.VALIDATED else DeploymentValidation.NONE,
    )
    mavenPublishing.signAllPublications()

    extensions.configure(PublishingExtension::class.java) {
        it.repositories.maven { maven ->
            maven.name = "installLocally"
            maven.url = isolated.rootProject.projectDirectory.dir("build/localMaven").asFile.toURI()
        }
    }
}
