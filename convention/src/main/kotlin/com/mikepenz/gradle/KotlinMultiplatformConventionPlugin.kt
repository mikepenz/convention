package com.mikepenz.gradle

import com.mikepenz.gradle.utils.compileSdkVersion
import com.mikepenz.gradle.utils.minSdkVersion
import com.mikepenz.gradle.utils.readFlag
import com.mikepenz.gradle.utils.readLocalProperties
import com.mikepenz.gradle.utils.tapmocEnabled
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.JsModuleKind
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import java.util.Properties

class KotlinMultiplatformConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        val localProperties = readLocalProperties()
        applyKtlintIfEnabled(localProperties)
        constrainAndroidToolDependencies()
        if (readFlag("com.mikepenz.multiplatform.enabled", true, localProperties)) {
            pluginManager.apply("org.jetbrains.kotlin.multiplatform")

            if (readFlag("com.mikepenz.targets.enabled", true, localProperties)) {
                if (readFlag("com.mikepenz.android.enabled", true, localProperties)) {
                    pluginManager.apply("com.android.kotlin.multiplatform.library")
                }

                extensions.configure(KotlinMultiplatformExtension::class.java) {
                    it.configureMultiplatformTargets(project = target, localProperties = localProperties)
                }
            }

            configurePublicationFormat(localProperties = localProperties)
        }

        if (readFlag("com.mikepenz.hotreload.enabled", false, localProperties)) {
            pluginManager.apply("org.jetbrains.compose")
            pluginManager.apply("org.jetbrains.compose.hot-reload")
        }

        if (!tapmocEnabled(localProperties)) configureJava(localProperties = localProperties)
        configureKotlin(localProperties = localProperties)

        if (!readFlag("com.mikepenz.compose.uiTestConfigurationCheck.enabled", false, localProperties)) {
            disableComposeUiTestConfigurationCheck()
        }
    }
}

/**
 * Compose Multiplatform 1.13+ registers `checkComposeUiTestConfigurationFor{Js,WasmJs}` (part of `check`), which fails if the
 * js / wasmJs target declares no executable binary (CMP-4906). Libraries don't declare one, so the check is disabled by default.
 * Modules running Compose UI tests on js / wasmJs can re-enable it via `com.mikepenz.compose.uiTestConfigurationCheck.enabled=true`.
 */
private fun Project.disableComposeUiTestConfigurationCheck() {
    tasks.named { it.startsWith("checkComposeUiTestConfigurationFor") }.configureEach {
        it.enabled = false
    }
}

fun KotlinMultiplatformExtension.configureMultiplatformTargets(
    project: Project,
    localProperties: Properties? = project.readLocalProperties(),
) {
    // COMPOSE COMPATIBLE TARGETS START
    val androidEnabled = project.readFlag("com.mikepenz.android.enabled", true, localProperties)
    val jvmEnabled = project.readFlag("com.mikepenz.jvm.enabled", true, localProperties)
    val wasmEnabled = project.readFlag("com.mikepenz.wasm.enabled", true, localProperties)
    val wasmBrowserEnabled = project.readFlag("com.mikepenz.wasm.browser.enabled", true, localProperties)
    val jsEnabled = project.readFlag("com.mikepenz.js.enabled", true, localProperties)
    val jsBrowserEnabled = project.readFlag("com.mikepenz.js.browser.enabled", true, localProperties)
    val composeNativeEnabled = project.readFlag("com.mikepenz.composeNative.enabled", true, localProperties)
    val nativeEnabled = project.readFlag("com.mikepenz.native.enabled", false, localProperties)
    // COMPOSE COMPATIBLE TARGETS FALSE

    applyDefaultHierarchyTemplate()

    // COMPOSE COMPATIBLE TARGETS START
    // AGP 9 (built-in Kotlin) no longer allows `com.android.library` / `com.android.application` together with KMP,
    // and Kotlin 2.5 deprecates `androidTarget`. Only the `com.android.kotlin.multiplatform.library` plugin is supported.
    if (androidEnabled && project.pluginManager.hasPlugin("com.android.kotlin.multiplatform.library")) {
        android {
            compileSdk {
                version = release(project.compileSdkVersion.first) {
                    minorApiLevel = project.compileSdkVersion.second
                }
            }
            minSdk = project.minSdkVersion(localProperties)
        }
    }

    if (jvmEnabled) {
        jvm()
    }

    if (wasmEnabled) {
        wasmJs {
            nodejs()
            if (wasmBrowserEnabled) browser()
        }
    }

    if (jsEnabled) {
        js {
            nodejs()
            if (jsBrowserEnabled) browser()
            compilerOptions {
                moduleKind.set(JsModuleKind.MODULE_UMD)
            }
        }
    }

    if (composeNativeEnabled) {
        macosArm64()

        iosArm64()
        iosSimulatorArm64()
    }
    // COMPOSE COMPATIBLE TARGETS END

    if (nativeEnabled) {
        // tier 2
        // note: `watchosX64`, `tvosX64` (and `macosX64`) and `watchosArm32` are errors as of Kotlin 2.5
        linuxX64()
        linuxArm64()
        watchosSimulatorArm64()
        watchosArm64()
        tvosSimulatorArm64()
        tvosArm64()

        // tier 3
        // androidNative* targets are deprecated as of Kotlin 2.5
        mingwX64()
        watchosDeviceArm64()
    }
}

internal fun KotlinMultiplatformExtension.android(action: com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget.() -> Unit) =
    this.extensions.configure(com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget::class.java, action)
