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

gradlePlugin {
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

