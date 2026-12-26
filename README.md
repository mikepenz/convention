# convention

A convention plugin used for various other open source projects.
Aim is to consolidate the main logic and simplify upgrades and maintenance.

## Usage

Define the plugin in the projects `libs.versions.toml` file:

```toml
[versions]
conventionPlugin = "{latest-version}"

[plugins]
conventionPlugin = { id = "com.mikepenz.convention.root", version.ref = "conventionPlugin" }
```

Add the following to the root `build.gradle.kts` file:

```kts
plugins {
    alias(libs.plugins.conventionPlugin)
    // plugins used by the convention plugins need to be on the build classpath
    alias(baseLibs.plugins.tapmoc) apply false
    // declare the Kotlin Gradle plugin (e.g. `kotlinJvm`, `kotlinMultiplatform` or `composeCompiler`).
    // Required for Android-only projects, otherwise AGP falls back to its own (older) Kotlin Gradle plugin version.
    alias(baseLibs.plugins.kotlinJvm) apply false
    // ...
}
```

Apply sub-plugins to the specific module:

```kts
plugins {
    id("com.mikepenz.convention.android-library")
    id("com.mikepenz.convention.kotlin-multiplatform")
    id("com.mikepenz.convention.compose")
    id("com.mikepenz.convention.publishing")
    // ...
}
```

> [!IMPORTANT]  
> The `version-catalog` plugin is required for the opinionated `android-*` plugins to work correctly.

> [!NOTE]
> Requires Gradle 9+, AGP 9+ (built-in Kotlin) and Kotlin 2.5+.

### Large projects

Recommended `gradle.properties` for consumers, following Android's [large project guidance](https://developer.android.com/build/large-projects):

```properties
# setting `jvmargs` replaces both defaults, so set the heap and the metaspace size
org.gradle.jvmargs=-Xmx8g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8 -XX:+HeapDumpOnOutOfMemoryError
org.gradle.caching=true
org.gradle.parallel=true
org.gradle.tooling.parallel=true
org.gradle.configuration-cache=true
org.gradle.configuration-cache.parallel=true
# incubating, see below
org.gradle.isolated-projects=true
```

[Isolated Projects](https://docs.gradle.org/current/userguide/isolated_projects.html) is supported by the convention plugins, with these limits:

- The Kotlin Gradle plugin (2.5.0) does not support it for JS and Wasm targets. Only enable it with `com.mikepenz.js.enabled=false` and `com.mikepenz.wasm.enabled=false`.
- With `com.mikepenz.ktlint.enabled=true`, ktlint is only applied to the root project and to modules using a convention plugin,
  as a project plugin can't configure other projects. To also cover the remaining modules, add this to `settings.gradle.kts`
  (ktlint has to be declared in the root project, `alias(baseLibs.plugins.ktlint) apply false`):

  ```kotlin
  gradle.lifecycle.afterProject {
      pluginManager.apply("org.jlleitschuh.gradle.ktlint")
  }
  ```

### Build classpath security constraints

The convention plugins raise BouncyCastle (pulled in by AGP, its lint tool and Paparazzi) to a version without the critical
advisory [GHSA-9pwp-9qqc-pr26](https://github.com/advisories/GHSA-9pwp-9qqc-pr26). This covers the build classpath, and the
lint and Paparazzi classpaths of modules applying a convention plugin. Projects no longer need their own `buildscript`
constraint for it.

### Migrating to convention 0.16.0 / version-catalog 0.27.0

- Paparazzi moved from the `dev.mikepenz.paparazzi` fork to upstream `app.cash.paparazzi`. `alias(baseLibs.plugins.paparazzi)`
  follows automatically. Upstream renders with layoutlib 17 (API 37): **re-record all snapshots once**. Like the fork, it
  requires Java 21.
- Generated preview tests are only regenerated while `composablePreviewPaparazzi.enable` is set, otherwise the committed
  file keeps its old `MAX_API_LEVEL`.
- The preview scanner and JUnit are added as `testImplementation` instead of `implementation` by the Paparazzi plugin.
- `com.mikepenz.kotlin.warningsAsErrors.enabled` is now a default, which `kotlin { compilerOptions { allWarningsAsErrors } }`
  overrides.
- A `consumer-rules.pro` in an Android library module is now packaged into the AAR, check existing files.
- ABI validation now includes modules which only contain the letters `app`, such as `mapper`. Run `updateKotlinAbi` once
  for those.

### Migrating to convention 0.14.0 / version-catalog 0.25.0

- Remove `alias(baseLibs.plugins.binaryCompatiblityValidator)` and any `kotlinAndroid` plugin usages from the build files, both were removed from the catalog.
- Add `alias(baseLibs.plugins.tapmoc) apply false` (unless `com.mikepenz.tapmoc.enabled=false`) and a Kotlin Gradle plugin (e.g. `alias(baseLibs.plugins.kotlinJvm) apply false`) to the root `build.gradle.kts`.
- Run `./gradlew updateKotlinAbi` once in projects with ABI validation enabled. The built-in validation also checks the Android target of KMP modules (`api/android/*.api`), and existing dumps still list the native targets removed in Kotlin 2.5.
- The catalog `minSdk` is now 24. Projects pinning a lower value via `com.mikepenz.android.minSdk` fail the manifest merger with dependencies requiring 24.
- `com.mikepenz.kotlin.version` must be 2.2 or newer (Kotlin 2.5 rejects language / api version 2.0 and 2.1). The same applies to included builds (e.g. a `plugin-build`) compiled with Kotlin 2.5.
- `com.mikepenz.compatPatrouille.enabled` is deprecated, use `com.mikepenz.tapmoc.enabled`.
- The deprecated `compose.*` dependency accessors of the Compose Multiplatform plugin map to catalog entries:
  - `compose.preview` -> `baseLibs.jetbrains.compose.ui.tooling.preview` (`org.jetbrains.compose.ui:ui-tooling-preview`, multiplatform `androidx.compose.ui.tooling.preview.Preview`)
  - `compose.uiTooling` -> `baseLibs.jetbrains.compose.ui.tooling` (`org.jetbrains.compose.ui:ui-tooling`)
  - `compose.components.uiToolingPreview` -> `baseLibs.jetbrains.compose.ui.tooling.preview` as well, replacing the `org.jetbrains.compose.ui.tooling.preview.Preview` imports with `androidx.compose.ui.tooling.preview.Preview`
- Settings files still referencing the shut down `maven.pkg.jetbrains.space` repositories can fail with misleading "plugin not found" errors (e.g. for `foojay-resolver-convention`), remove those repositories.

## Plugins

### `com.mikepenz.convention.root`

Applies optional root level tooling:

```properties
# applies the version catalog update plugin - disabled by default
com.mikepenz.version-catalog-update.enabled=true
# applies ktlint to all projects - disabled by default (see "Large projects" for isolated projects)
com.mikepenz.ktlint.enabled=true
```

### `com.mikepenz.convention.kotlin-multiplatform`

Applies the Kotlin Multiplatform plugin onto the respective module, and configures Java and Kotlin.
The Android target uses the `com.android.kotlin.multiplatform.library` plugin (`androidTarget` together with `com.android.library` is no longer supported with AGP 9 / Kotlin 2.5).

#### Configuration options

This plugin supports configurations per module

```properties
# applies the multiplatfrom plugin - enabled by default
com.mikepenz.multiplatform.enabled=true
# configures multiplatform targets - enabled by default
com.mikepenz.targets.enabled=true
# configure android target - enabled by default
com.mikepenz.android.enabled=true
# configure jvm target - enabled by default
com.mikepenz.jvm.enabled=true
# configure wasm target - enabled by default
com.mikepenz.wasm.enabled=true
# configure the browser environment for the wasm target (nodejs is always configured) - enabled by default
com.mikepenz.wasm.browser.enabled=true
# configure js target - enabled by default
com.mikepenz.js.enabled=true
# configure the browser environment for the js target (nodejs is always configured) - enabled by default
com.mikepenz.js.browser.enabled=true
# configure composeNative target - enabled by default
# note this only enables native targets which support compose
com.mikepenz.composeNative.enabled=true
# configure native target - disabled by default
# this enables native targets which do NOT support compose
com.mikepenz.native.enabled=true
# opt-in to the experimental Kotlin 2.5 `.kar` publication format (Kotlin Archive)
# publishes all non JVM / Android platform artifacts as a single archive - not set by default (KGP default format)
com.mikepenz.kotlin.publicationFormat=KOTLIN_ARCHIVE
# run Compose Multiplatform's `checkComposeUiTestConfigurationFor{Js,WasmJs}` tasks - disabled by default
# they fail for js / wasmJs targets without an executable binary (e.g. libraries), see CMP-4906
com.mikepenz.compose.uiTestConfigurationCheck.enabled=true
```

#### Kotlin compatibility

Projects are compiled with the latest Kotlin version from the version catalog, while targeting an older
Kotlin language / api version (via [tapmoc](https://github.com/GradleUp/tapmoc)) so libraries stay consumable by projects on older Kotlin versions.

```properties
# Kotlin version to be compatible with - defaults to 2.4.0 (minimum 2.2)
com.mikepenz.kotlin.version=2.4.0
# JVM target - defaults to 17
com.mikepenz.java.version=17
# use tapmoc to configure the compatibility - enabled by default (replaces the deprecated `com.mikepenz.compatPatrouille.enabled`)
com.mikepenz.tapmoc.enabled=true
# fail on Kotlin compiler warnings - enabled by default
com.mikepenz.kotlin.warningsAsErrors.enabled=true
```

> [!NOTE]
> The compatibility version applies to JVM / Android artifacts and Kotlin metadata.
> KLIB based targets (JS, Wasm, Native) are always written with the ABI version of the compiler used (e.g. 2.5.0), as producing
> KLIBs for an older ABI version is not supported. Kotlin Multiplatform consumers with JS, Wasm or Native targets therefore need
> the same or a newer Kotlin version.

> [!NOTE]
> `.kar` publications can only be consumed by Kotlin Multiplatform projects using Kotlin 2.5 or newer (JVM / Android artifacts
> are published separately and stay consumable by older versions). KGP fails the publication if the host can't build all targets
> (cross-compilation of Apple KLIBs works on any host, cinterop requires macOS).

#### ABI validation

Kotlin's built-in ABI validation (`checkKotlinAbi`, part of `check`, and `updateKotlinAbi`) replaces the
`org.jetbrains.kotlinx.binary-compatibility-validator` plugin. Reference dumps are stored in `api/`, using the same format.

```properties
# enable ABI validation - disabled by default. Set to `false` in a module's `gradle.properties` to opt-out a module
com.mikepenz.binary-compatibility-validator.enabled=true
```

Modules with `app` as a word in their name (e.g. `app`, `app-test`) are skipped. Android-only (AGP built-in Kotlin) modules are not supported by the
built-in ABI validation yet (Kotlin 2.5.0), and are skipped as well.

### `com.mikepenz.convention.kotlin`

Configures Kotlin for the module (`com.mikepenz.kotlin.variant`, defaults to `android`).
For the `android` variant no Kotlin plugin is applied, as AGP 9+ provides built-in Kotlin support (applying `org.jetbrains.kotlin.android` is no longer allowed).
Use `jvm` to apply the Kotlin JVM plugin, or `multiplatform` to apply the `com.mikepenz.convention.kotlin-multiplatform` plugin.

## `com.mikepenz.convention.android-application`

Applies the Android application plugin to the respecitve module.
This also has various opinionated configurations:

- Compose will be enabled (`com.mikepenz.compose.enabled`), applying the Compose compiler plugin
- VersionCode/Name are resolved via `VERSION_CODE`/`VERSION_NAME` from the `gradle.properties`
- Source & Target compile compatibility is set to JVM 17 (if tapmoc is disabled)
- Release builds are minified, `proguard-rules.pro` is applied if it exists
- Unit tests are disabled for release builds

## `com.mikepenz.convention.android-library`

Similar to `android-application`, without app specific configuration. A `consumer-rules.pro` in the module is packaged into
the AAR, `proguard-rules.pro` only applies when minifying the library itself.

## `com.mikepenz.convention.android-test`

Similar to `android-application`, without app specific configuration.

## `com.mikepenz.convention.compose`

Configures the compose plugin for the respective module.

```properties
# write compose compiler reports and metrics to `build/compose_compiler` - disabled by default
com.mikepenz.compose.reports.enabled=true
```

## `com.mikepenz.convention.publishing`

Configures publishing support for the respective module via the `com.vanniktech.maven.publish` plugin.
It also configures and enables `Dokka` for documentation (used for the javadoc jar).
Additionally, an `installLocally` repository is registered, publishing to the root `build/localMaven` directory.

# version-catalog

Common Version-Catalog with opinionated versioning and naming for various other open source projects.
Aim is to consolidate the key dependencies and plugins and their versions across projects.

## Usage

In the root `settings.gradle.kts` of the project. Specify the version catalog:

```kts

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        mavenLocal()
        // ...
    }

    versionCatalogs {
        create("baseLibs") {
            from("com.mikepenz:version-catalog:{latest-version}")
        }
    }
}
```

> [!NOTE]  
> The libs provided are required to be called `baseLibs` if you also intend to use the `convention` plugin.
> The `convention` plugin uses the `baseLibs` catalog to resolve the versions of various plugins.

# Testing

The functional tests build sample projects with the plugins. They require an Android SDK and are not part of `check`:

```bash
./gradlew convention:functionalTest
```

# Publishing

```bash
# maven central
./gradlew convention:publishAllPublicationsToMavenCentralRepository -PautomaticRelease=true
./gradlew version-catalog:publishAllPublicationsToMavenCentralRepository -PautomaticRelease=true
```

```bash
# maven local
./gradlew convention:publishToMavenLocal
./gradlew version-catalog:publishToMavenLocal
```

## License

    Copyright 2026 Mike Penz

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

       http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.
