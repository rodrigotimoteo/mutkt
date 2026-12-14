# Kotlin Multiplatform

**Since 0.7.0** (not released yet). 0.6.1, the version in the snippet below, registers no `mutkt` task on a multiplatform build: until the release, [build MutKt from source](getting-started.md#apply-the-plugin).

MutKt on Kotlin Multiplatform: the classes of one JVM target and its tests, KGP 2.1.10 through the latest 2.x, Gradle 8.11 or later (including 9.x). CI tests KGP 2.1.10 and 2.4.20.

`mutkt` mutates the main classes of a JVM target, with the common source sets compiled into it, and runs that target's tests (`jvmTest` for `jvm()`) against each mutant. The test classes, classpath and JVM settings come from the Test task `testTask` names ([dsl](dsl.md#test-task)), by default `<target>Test`; MutKt reads them without running that task.

`build.gradle.kts`:

```kotlin
plugins {
    kotlin("multiplatform") version "<kotlin version>"
    id("io.github.rodrigotimoteo.mutkt") version "0.6.1"
}

kotlin {
    jvm()
    sourceSets {
        jvmTest.dependencies {
            implementation(platform("org.junit:junit-bom:<junit version>"))
            implementation("org.junit.jupiter:junit-jupiter")
            runtimeOnly("org.junit.platform:junit-platform-launcher")
        }
    }
}

tasks.withType<Test> { useJUnitPlatform() }
```

```bash
./gradlew mutkt
```

The reports are in `build/reports/mutkt/`, as for a JVM project.

## Choosing the target

With one JVM target, MutKt uses it. The Kotlin Gradle plugin itself reports a second target of the same type as an error (`Kotlin Target 'jvm()' is already declared`), so `target` only matters on a build that gets past that. Then name the one to mutate:

```kotlin
kotlin {
    jvm()
    jvm("desktop")
}

mutkt {
    target = "desktop"   // tests: desktopTest
}
```

A build with several JVM targets and no `target` fails with `MutKt found several JVM targets (desktop, jvm): set mutkt { target = '<name>' }`. A `target` that is not a JVM target, or does not exist, fails with the names of the JVM targets. Run the task once per target by changing `target` (for example from the command line with a Gradle property read in the build script).

## What is mutated

- The `main` compilation of the target: its own source set (`jvmMain`) and the common source sets it depends on (`commonMain`). Survivors in common code show their source.
- Native, JS and wasm targets are not mutated. A project that has none but those fails with `MutKt needs a JVM target in the Kotlin Multiplatform plugin` and the names of its targets.
- The Android target of a multiplatform module (`androidTarget()`) is not supported yet. The rule for a module with both: `mutkt` and `mutktUpdateBaseline` belong to the JVM target, and the Android side (`com.android.library` or `com.android.application`) is left out, whatever the plugin order. `variant` is ignored, `testTask` defaults to `<target>Test` and the Android generated-class exclusions are not added. Code only the Android target compiles (`androidMain`) is not mutated, and a module without a JVM target fails with `MutKt needs a JVM target in the Kotlin Multiplatform plugin`.

## Plugin visibility

MutKt must see the Kotlin Gradle plugin's classes: declare `kotlin("multiplatform")` in the same `plugins { }` block as MutKt, as above, or in a parent project's (in the root with `apply false`). Otherwise the build fails with `MutKt cannot load the Kotlin Gradle plugin's classes`.
