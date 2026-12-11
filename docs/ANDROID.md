# Android

MutKt on Android: local unit tests on AGP 8.4 through 9.x, with JUnit 4 and Robolectric.

MutKt runs on Android application and library modules (`com.android.application`, `com.android.library`) with AGP 8.4 through 9.x and Gradle 8.11 or later, including 9.x (AGP 9 itself needs Gradle 9.1 or later). CI tests AGP 8.4.2, 8.13.2 and 9.5.3.

In 0.6.1, unset `variant` is `debug` and unset `engines` is `junit-jupiter` (so JUnit 4 tests need `engines = setOf("junit-vintage")`); the defaults described below are those of 0.7.0 ([versions](versions.md)).

It mutates the classes of one variant (Kotlin and Java, as AGP compiled them) and runs that variant's local unit tests (`src/test`) against each mutant. The test classes, classpath (Android library modules and AAR dependencies included) and JVM settings (`unitTests.all { }`) come from the variant's unit-test task, `test<Variant>UnitTest`, or from the Test task `testTask` names ([dsl](dsl.md#test-task)); MutKt reads them without running that task.

AGP 8.x, with the Kotlin Android plugin (`build.gradle.kts` of the module):

```kotlin
plugins {
    id("com.android.library") version "<AGP 8 version>"
    id("org.jetbrains.kotlin.android") version "<kotlin version>"
    id("io.github.rodrigotimoteo.mutkt") version "0.6.1"
}

android {
    namespace = "com.example.lib"
    compileSdk = 34
    testOptions { unitTests.all { it.useJUnitPlatform() } }
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:<junit version>"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

mutkt {
    variant = "debug"
}
```

AGP 9.x compiles Kotlin itself and rejects `org.jetbrains.kotlin.android`, so the plugins block drops it; the rest is the same:

```kotlin
plugins {
    id("com.android.library") version "<AGP 9 version>"
    id("io.github.rodrigotimoteo.mutkt") version "0.6.1"
}
```

In Groovy (`build.gradle`, AGP 8 shown; on AGP 9 drop the Kotlin plugin):

```groovy
plugins {
    id 'com.android.library' version '<AGP 8 version>'
    id 'org.jetbrains.kotlin.android' version '<kotlin version>'
    id 'io.github.rodrigotimoteo.mutkt' version '0.6.1'
}

android {
    namespace 'com.example.lib'
    compileSdk 34
    testOptions { unitTests.all { useJUnitPlatform() } }
}

mutkt {
    variant = 'debug'
}
```

`com.android.application` works the same way. `variant` defaults to the only variant of the `debug` build type, which is `debug` in a build without flavors and, say, `fossDebug` with one flavor; a build with several debug variants (`fossDebug`, `playDebug`) must name one, such as `variant = "fossDebug"`. A variant picked by default is named in the console. A variant that does not exist or has no unit tests fails the build with the variants that have unit tests and the line to set. On AGP 9 only the tested build type (`debug`) has unit tests: to use `variant = "release"`, set `android.onlyEnableUnitTestForTheTestedBuildType=false` in `gradle.properties`.

MutKt must see AGP's classes: declare the Android plugin in the same `plugins { }` block as MutKt, as above, or in a parent project's. In a multi-module build, declare both in the root with `apply false` and apply them in the modules:

```kotlin
// Root build.gradle.kts
plugins {
    id("com.android.application") version "<AGP version>" apply false
    id("io.github.rodrigotimoteo.mutkt") version "0.6.1" apply false
}
```

Each module that applies MutKt gets its own `mutkt` task, which mutates only that module's classes and writes its reports to the module's `build/reports/mutkt/` (`app/build/reports/mutkt/` for an `app` module). `./gradlew mutkt` runs every module's.

Classes the Android build generates (R, BuildConfig, Hilt and Dagger, view and data binding, Compose singletons) are excluded by default; [dsl.md](dsl.md#android-generated-classes) lists the globs and how to extend or replace them.

**JUnit 4 and Robolectric.** JUnit 4 tests, Robolectric's included, run on the vintage engine. With `engines` unset and a unit-test classpath that has JUnit 4, no JUnit Platform engine and no `junit-jupiter-api`, MutKt selects `junit-vintage` and adds it to its test JVMs, so the unit-test task can stay on JUnit 4 and `mutkt { }` needs no `engines`:

```kotlin
android {
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    testImplementation("junit:junit:<junit 4 version>")
    testImplementation("org.robolectric:robolectric:<robolectric version>")
}
```

A build that also registers another engine (Jupiter, say) but no vintage engine names both: `engines = setOf("junit-jupiter", "junit-vintage")`.

The mutants then run with the unit-test task's classpath, which holds Robolectric's resource config when `isIncludeAndroidResources` is on. The [Android sample](https://github.com/rodrigotimoteo/mutkt/tree/master/samples/android) is a working build with Robolectric tests on AGP 8 and 9.

## Troubleshooting

- **Baseline fails under Robolectric, the unit-test task passes.** Run `./gradlew mutkt --info`: with Robolectric on the test classpath, the first test JVM's launch log (`MutKt test JVM:`) ends with its `robolectric.*` system properties and the `robolectric.properties` files its class loader finds first for each package, each with its path and content, to compare with the unit-test task's. A known case that this does not explain, `Resources$NotFoundException: File (null) from resource ID`, is below.
- **Baseline fails with `Resources$NotFoundException: File (null) from resource ID`, the unit-test task passes.** A plugin in the build (an app's UI library, say) can wire resources only when a Test task is in the task graph. `mutkt` leaves Test tasks out of the graph so the tests do not run, so the resource APK Robolectric reads (`apk-for-local-test.ap_`) can hold placeholder drawables where the unit-test task's holds real ones. The failure message then lists the resource APKs under `build/` with their sizes and whether a Test task was in the graph. Request the unit-test task in the same invocation; `--tests` narrows it to a class, and as `mutkt` does not depend on it, it runs first and the baseline reads the real APK:

  ```bash
  ./gradlew :app:testDebugUnitTest --tests '*SomeTest' :app:mutkt
  ```
- **Baseline fails for another reason.** [Why do tests pass with the test task but fail in MutKt?](faq.md#why-do-tests-pass-with-the-test-task-but-fail-in-mutkt)
- **Code a screenshot test renders is NO_COVERAGE.** [Why is code a passing test calls NO_COVERAGE?](faq.md#why-is-code-a-passing-test-calls-no_coverage) covers Roborazzi.
- **Build fails with `MutKt cannot load the Android Gradle plugin's classes`.** [FAQ](faq.md#android-mutkt-cannot-load-the-android-gradle-plugins-classes).
- **Build fails with `variant 'release' has no unit tests`.** [FAQ](faq.md#android-variant-release-has-no-unit-tests).
- **R, BuildConfig or binding classes have no mutants.** [FAQ](faq.md#android-why-are-r-buildconfig-or-binding-classes-not-mutated).

## Not supported

Instrumented tests (`src/androidTest`, `connectedAndroidTest`, devices and emulators), more than one variant per run, test fixtures, screenshot tests, and `com.android.dynamic-feature`, `com.android.test` and the Android target of Kotlin Multiplatform modules, where MutKt tests the JVM target instead ([Kotlin Multiplatform](kmp.md#what-is-mutated)).