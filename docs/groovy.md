# Groovy DSL

The same settings as in Kotlin, for `build.gradle`. Applying the plugin is shown in [getting started](getting-started.md#apply-the-plugin) and [Android](ANDROID.md); every property is in the [DSL reference](dsl.md#settings).

```groovy
mutkt {
    targetClasses.add 'com.example.**'
    excludedClasses.add 'com.example.generated.**'
    excludedMethods.add 'toString'
    failBelowScore = 80
    threads = 2
    timeoutMs = 120000
    engines = ['junit-jupiter']
    excludeTags.add 'slow'
    reports { console = false }
}
```

| To | Write |
|---|---|
| Add to a list or set, keeping its defaults | `excludedClasses.add 'a.B'`, `operators.add 'strings'` |
| Replace it, defaults included | `excludedClasses = ['a.B']` |
| Add the Kotlin operators (0.7.0) | `operators.addAll(kotlinOperators)` |
| Move the result history | `historyFile = layout.projectDirectory.file('mutkt-history.json')` |
| Run on `check` | `tasks.named('check') { dependsOn 'mutkt' }` |
| Pick the Test task | `testTask = 'integrationTest'` |
| Replay one mutant (0.7.0) | `./gradlew mutkt '-Pmutkt.mutants=<id>'`, quoted since ids hold `$`, `(` and `;` |
