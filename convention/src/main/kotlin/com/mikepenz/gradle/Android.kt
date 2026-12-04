package com.mikepenz.gradle

import com.android.build.api.dsl.BuildType
import com.android.build.api.dsl.CommonExtension
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.HasUnitTestBuilder
import com.mikepenz.gradle.utils.compileSdkVersion
import com.mikepenz.gradle.utils.javaVersion
import com.mikepenz.gradle.utils.minSdkVersion
import com.mikepenz.gradle.utils.readLocalProperties
import com.mikepenz.gradle.utils.tapmocEnabled
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import java.util.Properties

internal fun Project.androidComponents(action: AndroidComponentsExtension<*, *, *>.() -> Unit) {
    extensions.configure(AndroidComponentsExtension::class.java, action)
}

/**
 * Configuration shared by all Android (application, library, test) convention plugins.
 */
internal fun Project.configureAndroidCommon(
    extension: CommonExtension,
    localProperties: Properties? = readLocalProperties(),
) {
    val minSdk = minSdkVersion(localProperties)
    val tapmoc = tapmocEnabled(localProperties)
    val javaVersion = javaVersion(localProperties)

    extension.apply {
        compileSdk {
            version = release(compileSdkVersion.first) {
                minorApiLevel = compileSdkVersion.second
            }
        }

        defaultConfig.minSdk = minSdk

        // with tapmoc, the Java / Kotlin compatibility is configured by tapmoc
        if (!tapmoc) {
            compileOptions.sourceCompatibility = JavaVersion.toVersion(javaVersion)
            compileOptions.targetCompatibility = JavaVersion.toVersion(javaVersion)
        }
    }

    // unit tests are only executed for the debug variants
    androidComponents {
        beforeVariants(selector().withBuildType("release")) { variantBuilder ->
            (variantBuilder as? HasUnitTestBuilder)?.enableUnitTest = false
        }
    }
}

/**
 * Applies the default R8 configuration. The module's `proguard-rules.pro` is only added if it exists, as AGP 9 fails
 * the build for missing proguard files (`android.proguard.failOnMissingFiles`).
 */
internal fun Project.configureProguardFiles(extension: CommonExtension, buildType: BuildType) {
    buildType.proguardFiles(extension.getDefaultProguardFile("proguard-android-optimize.txt"))
    val moduleRules = file("proguard-rules.pro")
    if (moduleRules.exists()) {
        buildType.proguardFiles(moduleRules)
    }
}
