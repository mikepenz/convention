import com.vanniktech.maven.publish.DeploymentValidation
import com.vanniktech.maven.publish.GradlePlugin
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.MavenPublishBaseExtension
import com.vanniktech.maven.publish.SourcesJar
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    // declare KGP once at the root, so all subprojects share one classloader / version
    alias(libs.plugins.kotlinJvm) apply false
    alias(libs.plugins.mavenPublish) apply false
    alias(libs.plugins.versionCatalogUpdate)
}

versionCatalogUpdate {
    sortByKey = false
    catalogFile = file("version-catalog/libs.versions.toml")

    keep {
        keepUnusedVersions = true
    }
}

// shared configuration of the Gradle plugin modules (`convention`, `settings-convention`)
subprojects {
    pluginManager.withPlugin("java-gradle-plugin") {
        extensions.configure<JavaPluginExtension> {
            toolchain.languageVersion = JavaLanguageVersion.of(17)
        }

        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions {
                /**
                 * Yay! Latest tools with compat flags 🎉
                 * See also https://docs.gradle.org/current/userguide/compatibility.html
                 * Gradle 9.x embeds Kotlin 2.2 -> Kotlin 2.5 no longer supports language versions 2.0/2.1
                 */
                languageVersion = KotlinVersion.KOTLIN_2_2
                apiVersion = KotlinVersion.KOTLIN_2_2
                // intentionally targeting the deprecated (but still supported) 2.2 language version
                freeCompilerArgs.add("-Xsuppress-version-warnings")
            }
            coreLibrariesVersion = "2.2.0"
        }
    }

    pluginManager.withPlugin("com.vanniktech.maven.publish") {
        if (!pluginManager.hasPlugin("java-gradle-plugin")) return@withPlugin
        extensions.configure<MavenPublishBaseExtension> {
            configure(
                GradlePlugin(
                    javadocJar = JavadocJar.Javadoc(),
                    sourcesJar = SourcesJar.Sources(),
                )
            )

            publishToMavenCentral(
                automaticRelease = hasProperty("automaticRelease"),
                validateDeployment = if (hasProperty("validateDeployment")) DeploymentValidation.VALIDATED else DeploymentValidation.NONE,
            )
            signAllPublications()
        }
    }
}
