package com.mikepenz.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Properties
import java.util.zip.ZipFile

class ConventionPluginsFunctionalTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val repository = File(System.getProperty("convention.rootDir"))

    @Test
    fun `warnings fail the build unless the module opts out on the kotlin extension`() {
        jvmModule("lib")
        file("lib/src/main/kotlin/A.kt", "@Deprecated(\"old\")\nfun old() = 1\n\nfun current() = old()\n")
        project("lib")

        assertTrue(runner(":lib:compileKotlin").buildAndFail().output.contains("warnings found and -Werror specified"))

        file("lib/build.gradle.kts", "kotlin { compilerOptions { allWarningsAsErrors.set(false) } }\n", append = true)
        runner(":lib:compileKotlin").build()
    }

    @Test
    fun `warnings fail the build if the kotlin plugin is applied before the android plugin`() {
        androidSdk()
        androidModule("lib", "com.mikepenz.convention.kotlin", "com.mikepenz.convention.android-library")
        file("lib/src/main/kotlin/A.kt", "@Deprecated(\"old\")\nfun old() = 1\n\nfun current() = old()\n")
        project("lib")
        // tapmoc does not support this order
        file("gradle.properties", "com.mikepenz.tapmoc.enabled=false\n", append = true)

        val output = runner(":lib:compileDebugKotlin").buildAndFail().output

        assertTrue(output, output.contains("warnings found and -Werror specified"))
    }

    @Test
    fun `consumer rules of an android library are packaged`() {
        androidSdk()
        androidModule("lib", "com.mikepenz.convention.android-library")
        file("lib/consumer-rules.pro", "-keep class com.example.Kept { *; }\n")
        project("lib")

        runner(":lib:assembleRelease").build()

        ZipFile(File(temp.root, "lib/build/outputs/aar/lib-release.aar")).use { aar ->
            val entry = checkNotNull(aar.getEntry("proguard.txt")) { "the AAR contains no consumer rules" }
            val rules = aar.getInputStream(entry).bufferedReader().readText()
            assertTrue(rules, rules.contains("com.example.Kept"))
        }
    }

    @Test
    fun `android lint does not use the vulnerable BouncyCastle`() {
        androidSdk()
        androidModule("lib", "com.mikepenz.convention.android-library")
        project("lib")

        val output = runner(":lib:dependencies", "--configuration", "androidLintTool").build().output

        assertTrue(output, output.contains("org.bouncycastle:bcprov-jdk18on:1.80.2 -> 1.86"))
    }

    @Test
    fun `paparazzi applied directly does not use the vulnerable BouncyCastle`() {
        androidSdk()
        androidModule("lib", "app.cash.paparazzi", "com.mikepenz.convention.android-library")
        project("lib")

        val output = runner(":lib:dependencies", "--configuration", "debugUnitTestRuntimeClasspath").build().output

        assertTrue(output, output.contains("org.bouncycastle:bcprov-jdk18on:1.80.2 -> 1.86"))
    }

    @Test
    fun `abi validation skips app modules only`() {
        listOf("mapper", "app-test", "app").forEach { jvmModule(it) }
        project("mapper", "app-test", "app")
        file("gradle.properties", "com.mikepenz.binary-compatibility-validator.enabled=true\n", append = true)

        val tasks = runner("checkKotlinAbi", "--dry-run").build().output.lines().filter { it.contains(":checkKotlinAbi") }

        assertEquals(tasks.toString(), listOf(":mapper:checkKotlinAbi"), tasks.map { it.substringBefore(' ') })
    }

    @Test
    fun `an unsigned release build is reported when signing is enabled`() {
        androidSdk()
        androidModule("app", "com.mikepenz.convention.android-application")
        project("app")
        file("gradle.properties", "com.mikepenz.android.signing.enabled=true\n", append = true)
        val warning = "no keystore is configured for the release build"

        assertTrue(runner(":app:help").build().output.contains(warning))

        file(
            "app/build.gradle.kts",
            """
            android {
                signingConfigs.create("own") { storeFile = file("own.jks") }
                buildTypes.getByName("release").signingConfig = signingConfigs.getByName("own")
            }
            """.trimIndent(),
            append = true,
        )
        assertFalse(runner(":app:help").build().output.contains(warning))
    }

    @Test
    fun `paparazzi plugin only adds test dependencies and passes task validation`() {
        androidSdk()
        androidModule("lib", "com.mikepenz.convention.android-library", PAPARAZZI)
        file("lib/build.gradle.kts", "composablePreviewPaparazzi { enable = true; packages = listOf(\"com.example\") }\n", append = true)
        // any other task reading the test sources, without ordering towards the generator
        file("lib/build.gradle.kts", "tasks.register<Copy>(\"collectTestSources\") { from(\"src/test\"); into(\"build/collected\") }\n", append = true)
        project("lib")
        file("gradle.properties", "com.mikepenz.ktlint.enabled=true\n", append = true)

        fun dependencies(configuration: String) = runner(":lib:dependencies", "--configuration", configuration).build().output
        assertFalse(dependencies("releaseRuntimeClasspath").contains("junit:junit"))
        assertTrue(dependencies("debugUnitTestRuntimeClasspath").contains("ComposablePreviewScanner:android"))

        // the tools reading the test sources, which the generator writes into
        val result: BuildResult = runner(
            ":lib:generateComposablePreviewPaparazziTests", ":lib:ktlintTestSourceSetCheck", ":lib:lintDebug", ":lib:collectTestSources",
        ).build()
        assertFalse(result.output, result.output.contains("without declaring"))
        assertTrue(File(temp.root, "lib/src/test/kotlin/generated/paparazzi/tests/GeneratedComposablePreviewPaparazziTests.kt").exists())
    }

    @Test
    fun `paparazzi plugin rejects multiplatform modules`() {
        androidSdk()
        file("lib/build.gradle.kts", "plugins {\n    id(\"com.mikepenz.convention.kotlin-multiplatform\")\n    id(\"$PAPARAZZI\")\n}\n")
        project("lib")

        val output = runner("help").buildAndFail().output

        assertTrue(output, output.contains("does not support Kotlin Multiplatform modules"))
    }

    @Test
    fun `ktlint can be enabled with isolated projects`() {
        jvmModule("lib")
        file("lib/src/main/kotlin/A.kt", "fun current() = 1\n")
        project("lib")
        file("gradle.properties", "com.mikepenz.ktlint.enabled=true\n", append = true)

        runner(":lib:ktlintCheck", "-Dorg.gradle.isolated-projects=true").build()
    }

    private fun jvmModule(name: String) {
        file("$name/build.gradle.kts", "plugins {\n    id(\"com.mikepenz.convention.kotlin\")\n}\n")
        file("$name/gradle.properties", "com.mikepenz.kotlin.variant=jvm\n")
    }

    private fun androidModule(name: String, vararg plugins: String) {
        val ids = plugins.joinToString("") { "    id(\"$it\")\n" }
        file("$name/build.gradle.kts", "plugins {\n$ids}\nandroid { namespace = \"com.example\" }\n")
        file("$name/src/main/AndroidManifest.xml", "<manifest />\n")
    }

    private fun project(vararg modules: String) {
        val catalog = File(repository, "version-catalog/libs.versions.toml").invariantSeparatorsPath
        file(
            "settings.gradle.kts",
            """
            dependencyResolutionManagement {
                repositories { google(); mavenCentral() }
                versionCatalogs { create("baseLibs") { from(files("$catalog")) } }
            }
            ${modules.joinToString("\n") { "include(\":$it\")" }}
            """.trimIndent(),
        )
        file("build.gradle.kts", "plugins {\n    id(\"com.mikepenz.convention.root\")\n}\n")
        file("gradle.properties", "org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g\nVERSION_NAME=1.0.0\nVERSION_CODE=1\n")
        androidSdkOrNull()?.let { file("local.properties", "sdk.dir=${it.invariantSeparatorsPath}\n") }
    }

    private fun runner(vararg arguments: String) = GradleRunner.create()
        .withProjectDir(temp.root)
        .withPluginClasspath()
        // kept outside of `build`, so dependencies are not downloaded again after `clean`
        .withTestKitDir(File(repository, ".gradle/testkit"))
        .withArguments(*arguments, *trustStore(), "--stacktrace")

    /**
     * The test builds use their own Gradle home. Pass on a custom trust store (e.g. of a proxy checking downloads), which
     * is typically configured in the `gradle.properties` of the regular one.
     */
    private fun trustStore(): Array<String> = System.getProperties().stringPropertyNames()
        .filter { it.startsWith("javax.net.ssl.trustStore") }
        .map { "-D$it=${System.getProperty(it)}" }
        .toTypedArray()

    private fun file(path: String, content: String, append: Boolean = false) {
        val file = File(temp.root, path)
        file.parentFile.mkdirs()
        if (append) file.appendText(content) else file.writeText(content)
    }

    private fun androidSdk() = assumeTrue("requires an Android SDK", androidSdkOrNull() != null)

    private fun androidSdkOrNull(): File? {
        val local = File(repository, "local.properties").takeIf { it.isFile }?.let { properties ->
            Properties().apply { properties.inputStream().use { load(it) } }.getProperty("sdk.dir")
        }
        return (local ?: System.getenv("ANDROID_HOME"))?.let(::File)?.takeIf { it.isDirectory }
    }

    private companion object {
        const val PAPARAZZI = "com.mikepenz.convention.composable-preview-scanner.paparazzi-plugin"
    }
}
