# Mutants

A mutant is one small change to the compiled bytecode of one of your methods. MutKt runs your tests against it: if none fails, the tests do not notice that change.

| Term | Meaning |
|---|---|
| Operator | The kind of change, such as `negate-conditionals`; [all of them](operators.md#reference) |
| Site | One place in a method an operator can change |
| Id | `operator:class#method(descriptor)return:ordinal`, such as `conditionals-boundary:com.example.Range#inside(I)Z:1` |

## Which mutants a run makes

- **Operators.** Eight run by default; the rest are opt-in through `operators`. `operators.addAll(kotlinOperators)` (0.7.0) adds the [Kotlin preset](operators.md#kotlin-preset).
- **Classes.** The `main` classes of the module (on Android, of one variant), narrowed by [`targetClasses`, `excludedClasses` and `excludedMethods`](dsl.md#class-selection).
- **Noise filters.** Sites in code you did not write are left out ([noise filters](operators.md#noise-filters)).
- **Your suppressions.** `@SuppressMutations` skips a class or a function ([equivalent mutants](faq.md#equivalent-mutants)).
- **Inline functions (0.7.0).** A project `inline fun` is mutated in each caller's copy ([where the mutants are](faq.md#where-are-the-mutants-of-my-inline-functions)).

An id names a position, not a piece of code, so it can move when the method or the MutKt version changes ([survivor baseline](dsl.md#survivor-baseline)).
