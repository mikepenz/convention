plugins {
    id("org.jetbrains.kotlin.jvm")
    id("java-gradle-plugin")
    id("com.vanniktech.maven.publish")
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.composeCompiler.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.mavenPublish.gradlePlugin)
    compileOnly(libs.dokka.gradlePlugin)
    compileOnly(libs.versionCatalogUpdate.gradlePlugin)
    compileOnly(libs.tapmoc.gradlePlugin)

    // AGP (up to at least 9.5.3) pulls in a BouncyCastle version with a critical advisory (GHSA-9pwp-9qqc-pr26).
    // These constraints are published with the plugin, and raise the version on the consumer's build classpath.
    constraints {
        implementation(libs.bouncycastle.bcpkix)
        implementation(libs.bouncycastle.bcprov)
        implementation(libs.bouncycastle.bcutil)
    }
}

// Functional tests build sample projects with the plugins. They need an Android SDK, and are therefore not part of
// `check`, run them via `./gradlew convention:functionalTest`.
val functionalTest: SourceSet by sourceSets.creating

/** Third party plugins the convention plugins apply, put on the build classpath of the test projects. */
val pluginsUnderTest: Configuration by configurations.creating {
    isCanBeConsumed = false
    extendsFrom(configurations.compileOnly.get(), configurations.implementation.get())
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        // Paparazzi requires Java 21
        attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 21)
    }
}

fun marker(plugin: Provider<PluginDependency>): Provider<String> =
    plugin.map { "${it.pluginId}:${it.pluginId}.gradle.plugin:${it.version.requiredVersion}" }

dependencies {
    pluginsUnderTest(marker(libs.plugins.ktlint))
    pluginsUnderTest(marker(libs.plugins.paparazzi))

    "functionalTestImplementation"(libs.junit)
    "functionalTestImplementation"("org.jetbrains.kotlin:kotlin-stdlib:${libs.versions.kotlin.get()}")
}

tasks.pluginUnderTestMetadata {
    pluginClasspath.from(pluginsUnderTest)
}

tasks.register<Test>("functionalTest") {
    group = "verification"
    description = "Builds sample projects with the convention plugins."
    testClassesDirs = functionalTest.output.classesDirs
    classpath = functionalTest.runtimeClasspath
    // tests are skipped without an Android SDK, and depend on downloaded dependencies, so never reuse a result
    doNotTrackState("depends on the local Android SDK and downloaded dependencies")
    // the sample builds run on the JVM of the tests
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
    systemProperty("convention.rootDir", rootDir.absolutePath)
    // forward a custom trust store to the sample builds, see the test
    listOf("javax.net.ssl.trustStore", "javax.net.ssl.trustStoreType", "javax.net.ssl.trustStorePassword").forEach { key ->
        providers.systemProperty(key).orNull?.let { systemProperty(key, it) }
    }
}

gradlePlugin {
    testSourceSets(functionalTest)

    plugins {
        register("root") {
            id = "com.mikepenz.convention.root"
            implementationClass = "com.mikepenz.gradle.RootConventionPlugin"
        }

        register("kotlin") {
            id = "com.mikepenz.convention.kotlin"
            implementationClass = "com.mikepenz.gradle.KotlinConventionPlugin"
        }

        register("kotlinMultiplatform") {
            id = "com.mikepenz.convention.kotlin-multiplatform"
            implementationClass = "com.mikepenz.gradle.KotlinMultiplatformConventionPlugin"
        }

        register("androidApplication") {
            id = "com.mikepenz.convention.android-application"
            implementationClass = "com.mikepenz.gradle.AndroidApplicationConventionPlugin"
        }

        register("androidLibrary") {
            id = "com.mikepenz.convention.android-library"
            implementationClass = "com.mikepenz.gradle.AndroidLibraryConventionPlugin"
        }

        register("androidTest") {
            id = "com.mikepenz.convention.android-test"
            implementationClass = "com.mikepenz.gradle.AndroidTestConventionPlugin"
        }

        register("compose") {
            id = "com.mikepenz.convention.compose"
            implementationClass = "com.mikepenz.gradle.ComposeConventionPlugin"
        }

        register("publishing") {
            id = "com.mikepenz.convention.publishing"
            implementationClass = "com.mikepenz.gradle.PublishingConventionPlugin"
        }

        create("composablePreviewPaparazziPlugin") {
            id = "com.mikepenz.convention.composable-preview-scanner.paparazzi-plugin"
            implementationClass = "com.mikepenz.gradle.previewscanner.ComposablePreviewPaparazziPlugin"
            displayName = "Composable Preview Paparazzi Generator"
            description =
                "A Gradle plugin that generates and executes Paparazzi test files for screenshot testing Composable Previews. https://github.com/sergio-sastre/ComposablePreviewScanner/"
        }
    }
}

