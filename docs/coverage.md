# Coverage and test selection

MutKt first runs your tests on the original classes (the baseline), which must pass, and records which tests reach each mutant. A mutant then runs only those tests. No JaCoCo or Kover setup is needed.

| Case | Tests the mutant runs |
|---|---|
| Reached by some test classes | Those classes, in baseline order (single methods for Jupiter where that is safe) |
| Reached by no test | None: NO_COVERAGE |
| Reached outside any test class, in a `lazy { }` of an object or top-level property, or in a class that cannot be instrumented | Every selected test ([details](faq.md#which-tests-run-against-a-mutant)) |

Coverage says a test ran the code, not that it checked the result. For a NO_COVERAGE mutant on code a test seems to call, see [why](faq.md#why-is-code-a-passing-test-calls-no_coverage); tests that run code in another JVM [do not count](faq.md#why-are-testkit-and-spawned-jvm-tests-not-counted).

## Which tests are selected

| Narrowed by | See |
|---|---|
| The Test task MutKt reads (`testTask`), its `filter` and its `include`/`exclude` patterns | [test task](dsl.md#test-task), [filter](dsl.md#the-test-tasks-filter) |
| `includeTests`, `excludeTests` | [test classes](dsl.md#test-classes) |
| `engines` (unset: every registered engine MutKt knows, since 0.7.0; `junit-jupiter` in 0.6.1) | [engines](dsl.md#engines) |
| `includeTags`, `excludeTags` | [settings](dsl.md#settings) |

The design is in [ADR 0010](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/adr/0010-per-test-coverage.md).
