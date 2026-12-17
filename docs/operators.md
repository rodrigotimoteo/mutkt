# Operators

Operators run when `operators` is empty (the default) are marked default-on; the others are opt-in until proven on real projects, and run only when their id is listed (`mutkt { operators.addAll(...) }`, see [dsl.md](dsl.md)). Listing ids selects exactly those: to run every operator, list all of them. For the Kotlin-specific ones on top of the defaults, use the [Kotlin preset](#kotlin-preset).

## Kotlin preset

**Since 0.7.0**, as are the `logical-connectives`, `precondition-removal`, `constants` and `delay-zero` operators, [log-only code](#log-only-code) and [skipped-site counts](#skipped-site-counts).

`operators.addAll(kotlinOperators)` runs the eight default-on operators plus `sealed-when`, `null-safety`, `data-class-copy`, `when-switch` and `stdlib-swap`, the operators that look at what Kotlin compiles to (`when`, null checks, `copy`, stdlib calls). The set includes the defaults because a non-empty `operators` runs exactly its ids, so the line is additive:

```kotlin
mutkt {
    operators.addAll(kotlinOperators)
}
```

The same line works in Groovy. Add more ids after it (`operators.add("strings")`) to go beyond the preset.

Rule: the preset is the Kotlin-specific opt-in operators without the coroutine timing ones. Left out: `coroutine`, `delay-zero` and `flow`, because `delay` calls, fire-and-forget `launch` and flattening calls whose inner flows never suspend are equivalent by design and common in coroutine code; and `precondition-removal`, because a precondition no test violates survives as its signal, which suits a project that tests rejected input, not a default. No run of the corpus has enabled the opt-in operators yet (the 0.6.1 and 0.7.0 reports are default-only), so the choice rests on the equivalent-mutant notes here and in the [changelog](https://github.com/rodrigotimoteo/mutkt/blob/master/CHANGELOG.md), not on measured shares.

| Id | Default | Summary |
|---|---|---|
| `negate-conditionals` | yes | Inverts an integer or reference comparison |
| `arithmetic` | yes | Swaps `+`/`-`, `*`/`/`, `%` to `*` |
| `conditionals-boundary` | yes | Moves a comparison boundary (`<` to `<=`) |
| `null-returns` | yes | Returns null from a method whose return may be null |
| `return-vals` | yes | Returns zero from a numeric method |
| `empty-returns` | yes | Returns an empty array or collection, or `""` for a non-null String |
| `true-returns` | yes | Returns true from a boolean method |
| `false-returns` | yes | Returns false from a boolean method |
| `constructor-calls` | no | Replaces a construction with null |
| `increments` | no | Flips the sign of `i++` / `i += n` |
| `void-method-calls` | no | Removes a void call |
| `non-void-method-calls` | no | Replaces a call's result by its default value (null only where it may be null) |
| `sealed-when` | no | Makes one `when` branch unreachable |
| `null-safety` | no | Flips null branches, drops the uninitialized check of `lateinit` reads |
| `data-class-copy` | no | Replaces a data class `copy` call by its receiver |
| `coroutine` | no | Replaces a coroutine builder or suspend call by its default value |
| `when-switch` | no | Sends an Int or String `when` case to the else branch, or the else to the first case |
| `remove-negation` | no | Removes a unary minus (`-x` to `x`) |
| `stdlib-swap` | no | Swaps a Kotlin stdlib call for its opposite (`first`/`last`, `any`/`none`, `take`/`drop`) |
| `extreme` | no | Replaces a whole method body with a default return (finds pseudo-tested methods) |
| `strings` | no | Empties a string literal or drops one part of a string template or concatenation (checks messages) |
| `logical-connectives` | no | Swaps `&&` and `\|\|` between two adjacent conditions of a compiled condition (checks that each operand matters) |
| `precondition-removal` | no | Removes an inlined `require`, `check`, `requireNotNull` or `checkNotNull` (checks that invalid input is rejected) |
| `constants` | no | Shifts an int or long constant by one (`5` to `6` and `4`) |
| `delay-zero` | no | Replaces the time a coroutine `delay` waits by zero |
| `flow` | no | Swaps the flattening of a Flow call (`flatMapConcat` to `flatMapLatest`, `flatMapMerge` to `flatMapConcat`) |

Opt-in operators have sites in most Kotlin code and several yield mostly equivalent mutants (calls with no observable effect, parameter checks), so enabling them is a deliberate choice. A file can therefore have no mutant with the defaults: null checks and `?.` belong to `null-safety`, and calls such as a class that only forwards to a logger interface belong to `void-method-calls`. Parity with the legacy engine is checked for every operator, default or not ([parity.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/parity.md)).

## Reference

| Id | Bytecode change | Kotlin before / after | Known equivalent mutants |
|---|---|---|---|
| `negate-conditionals` | `IFEQ`/`IFNE`, `IFLT`/`IFGE`, `IFGT`/`IFLE`, `IF_ICMPEQ`/`IF_ICMPNE`, `IF_ICMPLT`/`IF_ICMPGE`, `IF_ICMPGT`/`IF_ICMPLE`, `IF_ACMPEQ`/`IF_ACMPNE` swap to their negation | `if (a < b)` compiles to `IF_ICMPGE`, mutated to `IF_ICMPLT` (condition inverted) | Rare; a condition guarding two identical branches. `IFNULL`/`IFNONNULL` are never emitted: null checks belong to `null-safety`, which is Kotlin-only, so no operator mutates them in a Java class (intended). |
| `arithmetic` | I/L/F/D `ADD`<->`SUB`, `MUL`<->`DIV`, `REM`->`MUL`. Unary `NEG`, `IINC` and string concatenation are not sites. | `a + b` / `a - b`; `a * b` / `a / b`; `a % b` / `a * b` | `x + 0`, `x - 0`, `x * 1`, `x / 1`; `x * 0` vs `x / 0` is not equivalent for int (throws). |
| `conditionals-boundary` | `IFGE`<->`IFGT`, `IFLE`<->`IFLT`, `IF_ICMPGE`<->`IF_ICMPGT`, `IF_ICMPLE`<->`IF_ICMPLT`. Long and double compare via `LCMP`/`DCMPx` then `IFxx`, so they are covered by the `IF*` rows. `IF_ACMP*` is not mutated. | `a < b` / `a <= b`; `x >= 0` / `x > 0` | Loop or range bounds where the equal case is unreachable (`i < n` with `i != n` guaranteed); `> Int.MAX_VALUE`-style guards |
| `null-returns` | `ARETURN` becomes `POP`, `ACONST_NULL`, `ARETURN` for methods returning an object type, except arrays and `java.util` `List`, `Set`, `Map`, `Collection` (left to `empty-returns`). A method of a Kotlin class (one carrying `kotlin.Metadata`) that kotlinc declares non-null (`@org.jetbrains.annotations.NotNull` on the method) is not a site: null is impossible there in Kotlin and callers fail with an NPE at once. The `invokeSuspend` of a suspend lambda returns `Object`, so there the declared return type is read from the class's `kotlin.Metadata`: a lambda declared to return a non-null class type (`suspend () -> String`, and every `suspend () -> Unit`) is not a site; a nullable, platform or generic one is, and so is one whose metadata is missing or unreadable. Nullable returns and those of unknown nullability are sites: kotlinc annotates no private member, generic `T` or inferred platform type, and in a Java class the annotation is not trusted. An `ARETURN` of a value [already returned](#values-already-returned) as null or as `GETSTATIC kotlin/Unit.INSTANCE` is not a site (the trailing `Unit` of a suspend lambda or any method typed `Object`: callers never read a `Unit` result). | `fun find(): User? = cache[id]` / `return null` | Methods whose result callers never use; a return already null on every path that reaches it through a merge label |
| `return-vals` | `IRETURN`/`LRETURN`/`FRETURN`/`DRETURN` become `POP`/`POP2`, zero constant, same return. Boolean (`Z`) returns, reference returns, `void` and returns of a value [already returned](#values-already-returned) as zero (`ICONST_0`/`LCONST_0`/`FCONST_0`/`DCONST_0`, `BIPUSH`/`SIPUSH 0`, `LDC` of `0`, `0L`, `0f` or `0.0`) are not sites; `-0.0` is a value of its own and stays a site. | `return x` / `return 0` (`0L`, `0f`, `0.0`) | Primitive fields/values that are already zero |
| `empty-returns` | `ARETURN` becomes `POP`, an empty value, `ARETURN` for methods returning an array (`new T[0]`, component type kept) or `java.util` `List`, `Set`, `Map`, `Collection` (`Collections.emptyList()`/`emptySet()`/`emptyMap()`; `Collection` gets an empty list), and for a `String` method of a Kotlin class that kotlinc declares non-null (`LDC ""`; a nullable or unknown `String` is `null-returns`' site). A method whose name has a `-` (mangled for a value class, such as `constructor-impl`) gets no `""`, since the `String` may be a value class's underlying value and `""` would bypass its `init` checks. In a non-null `String` method an `ARETURN` of a null (the unreachable return after a `lateinit` getter's throw) is not a site. Delegates kotlinc emits (a multifile facade, a `@JvmStatic` companion function, `DefaultImpls`) get their own `""` mutant, as they already got null ones. The empty value is the shared `java.util.Collections` singleton, a fresh zero-length array or `""`. A return of a value [already returned](#values-already-returned) as an empty-collection factory call, a zero-length array creation or `LDC ""` is not a site, nor is one wrapped in a value class, which erases to its underlying value: `UByteArray(0)` (and the other unsigned arrays) or a value class constructed from an already empty array or collection. | `return items` / `return emptyList()`; `return name` / `return ""` | Methods whose result callers never use; a return already empty on every path that reaches it through a merge label |
| `true-returns` | In methods whose descriptor ends in `Z`, `IRETURN` becomes `POP`, `ICONST_1`, `IRETURN`, whatever computed the value (constant, local, comparison, call). An `IRETURN` of a value [already returned](#values-already-returned) as `ICONST_1` is not a site. | `return a > 0` / `return true` | Methods that already return true on every path through a merge label; unused results. Shares each `IRETURN` with `false-returns` but the mutants differ. |
| `false-returns` | Same as `true-returns` with `ICONST_0`. | `return a > 0` / `return false` | As `true-returns` with false |
| `constructor-calls` | The whole `NEW`, `DUP`, args, `INVOKESPECIAL <init>` sequence is replaced by the args popped (`POP`/`POP2` per descriptor) and `ACONST_NULL`. Nested constructions are separate sites (inner first). `super()`/`this()` calls, `StringBuilder` constructions (string templates), constructions directly followed by `ATHROW` (`throw X()`) or `ARETURN` (a returned construction is `null-returns` territory) and any other shape are not sites. | `Box(a)` / `null` (callers fail with an NPE, or null reaches a null-checked parameter) | Objects whose constructor has no effect and whose value is never used |
| `increments` | `IINC` with a non-zero increment has its sign flipped (`i++` to `i--`, `i += 5` to `i -= 5`). Wide `IINC` (increments beyond a byte) is flipped too, except -32768, which has no positive counterpart. Kotlin emits `IINC` only for small int constants (`i += 1000` is `IADD`, a site of `arithmetic`); long, float and double increments are also `ADD`. | `i++` / `i--`; loop counters of `for`, `while` and `do` | A counter whose value is never read; loops that then never end are reported as TIMEOUT, not equivalent |
| `void-method-calls` | An `INVOKEVIRTUAL`/`INVOKEINTERFACE`/`INVOKESTATIC` returning `void` is replaced by pops for its arguments (`POP2` for long/double) and receiver, or a `NOP` when nothing is on the stack. Void `JobKt` statics (`ensureActive`) belong to `coroutine`. `INVOKESPECIAL` is a site only for a private method of the class itself (the call's owner is the class being mutated; no debug info needed); constructors and super calls, `invokedynamic` and compiler plumbing (`kotlin/jvm/internal/*` such as `Intrinsics`, `kotlin/coroutines/intrinsics/*`, `kotlin/coroutines/jvm/internal/*`, `ResultKt`) are not sites. | `log(x)` / (call removed) | Calls without observable effect (logging, caches, idempotent setters). String templates compile to `StringBuilder.append`/`toString` calls and `Intrinsics.areEqual` backs `==`: all become noisy, mostly equivalent mutants, so `kotlin/jvm/internal/*` (including `Intrinsics`) is skipped but `StringBuilder` calls are not. |
| `non-void-method-calls` | An invoke returning a value is replaced by the same pops and the return type's default: `ICONST_0` (int, boolean, byte, char, short), `LCONST_0`, `FCONST_0`, `DCONST_0`, `ACONST_NULL` (objects and arrays). A call whose callee is declared non-null by kotlinc in a Kotlin class is not a site; the callee is looked up in the owner and its supertypes on the project and test runtime classpath, and a `foo$default` bridge counts as `foo`. An unknown callee (not on the classpath, private, generic, Java or JDK, or annotated in a Java class) stays a site. `kotlin/Unit` returns and suspend calls (last parameter `Continuation`) are not sites; exclusions as for `void-method-calls`; data class `copy` calls belong to `data-class-copy`; coroutine builder and suspend calls belong to `coroutine`. | `val n = repo.count()` / `val n = 0`; `repo.find(id)` / `null` for a nullable or Java result | Results already zero/null; results that are discarded or only used by logging. Overlaps by effect, not by bytes, with `null-returns`/`return-vals` for `return f()`. |
| `sealed-when` | Makes one `when` branch unreachable. A type test becomes false (`INSTANCEOF` is replaced by `POP`, `ICONST_0`; the object-branch `Intrinsics.areEqual(subject, X.INSTANCE)` by `POP2`, `ICONST_0`) when the same local is tested at least twice in the method, so a branch is skipped for the next one or the else path. An enum `when` (`TABLESWITCH`/`LOOKUPSWITCH` on `ordinal()`: with the `$WhenMappings` array, or directly when the `ordinal()` owner is an enum class the generator can read from the analysed classes, the classpath or the JDK; an owner it cannot read is not assumed to be an enum, so a direct `when (e.ordinal)` over it has no site, and a plain class with its own `ordinal()` method is never one) gets one site per body: its cases are redirected to the switch default (cases already going to the default, such as the unmapped ordinal 0 of a nullable `when`, are not sites). A lone type test, tests on different locals, a one-entry enum `when` (a plain comparison, left to `negate-conditionals`) and Int or String switches are not sites. | `is Circle -> a` / branch never taken: falls to the next branch, the else, or `NoWhenBranchMatchedException`; `Color.RED -> 1` / `RED` goes to the default | A branch whose body equals the else body; the last branch of an exhaustive when whose type the subject can never have. The rule fires on any two type tests of one local, sealed hierarchy or not (the operator sees no class hierarchy), and a reused local slot can credit tests of two unrelated variables to one chain. Site descriptions name the switch key (a `$WhenMappings` index), not an enum entry or ordinal. |
| `null-safety` | `IFNULL`<->`IFNONNULL` swap. A call to `kotlin/jvm/internal/Intrinsics.throwUninitializedPropertyAccessException` is replaced by a pop of its argument (the compiler follows the call with `ACONST_NULL`, so the getter then returns null). `Intrinsics.checkNotNull` (`!!`, non-null casts), `checkNotNullExpressionValue` (platform-type results), `checkNotNullParameter` (the check kotlinc inserts for each non-null parameter), `throwNpe` and `throwJavaNpe` are not sites. Only classes carrying `@kotlin.Metadata` have sites (a Java null check is the author's own: no operator, this one or `negate-conditionals`, mutates a Java `IFNULL`/`IFNONNULL`, by design); methods the framework skips (constructors) get no site. | `s?.length`, `s ?: d`, `s == null` flip their branch; a read of an unset `lateinit` property yields null instead of throwing | Parameter checks are not mutated: Kotlin callers cannot pass null, so removing one is equivalent unless Java or reflection calls in (0 kills of 524 such survivors on the e2e corpus). The checks of `!!`, casts and platform types are not mutated: removing one shows only to a test that passes null there, and a later dereference mostly throws anyway. Still equivalent: a flipped branch where both arms agree. Legacy 0.3.3 removed parameter, `!!` and platform-type checks. |
| `data-class-copy` | A call recognised as a data class copy is replaced by pops for its arguments (`POP2` for long/double), leaving the receiver on the stack as the result (for `copy$default` the receiver is its first argument): the arguments are still evaluated, with their side effects, and only the state update is omitted, including the constructor's `init` checks on the new values. Two shapes: `INVOKEVIRTUAL owner.copy(...)` with at least one argument returning `owner`, and `INVOKESTATIC owner.copy$default(owner, ..., int, Object)` returning `owner` (the default-argument bridge). The data class is the callee's, in a class the operator never sees (only the class under mutation is known), so the rule is structural: a plain class with a same-shaped `copy` method is a site too. Independent of the order of methods and classes. Lookalikes that are not data classes (`Bitmap.copy`, a user `copy` returning its own type) are claimed by this operator, not by `non-void-method-calls`. A value class property mangles the name to `copy-<hash>`: such calls are not matched and stay `non-void-method-calls` sites. | `p.copy(x = 1)` / `p` (only a check of `x` tells them apart) | Copies whose result is unused; copies whose new values equal the old ones, `copy()` without arguments included (only `===` or a later write to a `var` property of the copy shows the shared object). Calls of this shape are not sites of `non-void-method-calls`, so they get no null mutant, which any read of an unchanged property would kill. |
| `coroutine` | A static call on `kotlinx/coroutines/BuildersKt` (`launch`, `async`, `runBlocking`, `withContext`) or `JobKt` (`Job()`, `ensureActive`), or a call of a suspend function (`INVOKESTATIC`/`INVOKEVIRTUAL`/`INVOKEINTERFACE`, or `INVOKESPECIAL` of a private method of the class itself, whose descriptor ends `Lkotlin/coroutines/Continuation;)Ljava/lang/Object;`, or `Continuation;` followed by one `I` per default mask (one per 32 parameters) and `Ljava/lang/Object;)Ljava/lang/Object;` for the `foo$default` bridge of a suspend call with default arguments), is replaced by pops for its arguments and receiver and the return type's default (null for objects, nothing for `void`). The suspension marker `IntrinsicsKt.getCOROUTINE_SUSPENDED()`, the `kotlin/coroutines/intrinsics/*` and `jvm/internal/*` helpers, `ResultKt.throwOnFailure` and `Boxing` are never sites, so label switches and suspension checks stay as the compiler wrote them: the replaced call simply completes at once with null. The call that resumes a suspend function from its continuation class (an `invokeSuspend(Object)` of a class whose superclass is `kotlin/coroutines/jvm/internal/ContinuationImpl`; suspend lambdas extend `SuspendLambda` and keep their sites) is not a site. `GlobalScope` has no statics: `GlobalScope.launch` is a `BuildersKt` call. Independent of the order of methods. | `val j = launch { work() }` / `val j = null` (`j.join()` fails with an NPE); `launch { work() }` as a statement / the launch is dropped; `val n = fetch()` / `null` (callers unboxing it fail with an NPE) | `delay(...)` (a skipped delay changes timing only); calls whose result is unused and whose effect is covered by `launch` fire-and-forget tests that do not wait. Needs kotlinx.coroutines on the mutated code's classpath to produce builder sites; suspend calls need only the stdlib. Calls of this shape are not sites of `void-method-calls` or `non-void-method-calls` (they would emit the same mutant). |
| `when-switch` | A `TABLESWITCH`/`LOOKUPSWITCH` (a `when` over Int, Char or String constants) gets one site per body that redirects its cases to the switch default (cases already going there are not sites; cases sharing a body move together), and one site that redirects the default to the case with the lowest key that does not already go there. A String `when` with at least three branches switches on `hashCode()`, and under each hash case checks `s.equals("constant")` for every constant with that hash, each check jumping to its body. There each constant is its own site, also when constants share a hash or a body: its check jumps to the default instead. The default goes to the body of the first constant checked under the lowest hash (sending it to the check would fail and come back, an equivalent mutant by construction), and descriptions name the constants. A hash case whose checks skip on a mismatch (javac's two-stage switch, whose first switch only sets an index for a second one) is redirected as a whole and gives no default site; the second switch is an Int switch with its own sites. A switch on an `ordinal()` call (an enum `when`, through `$WhenMappings` or directly, and any user `ordinal()` method) is left to `sealed-when`, whatever classes the generator can read. A sealed `when` that kotlinc compiles for JDK 21 with `-Xwhen-expressions=indy` (`invokedynamic typeSwitch` followed by a `TABLESWITCH` on the index it returns) has a site per branch like any Int switch; it has no `sealed-when` sites, which look for type tests. The `label` switch of a coroutine state machine (in a suspend function or `invokeSuspend`) is not a site. A `when` in a finally block is one site per branch that changes every copy. Two-branch String `when`s and `when`s with non-constant conditions compile to comparisons (`negate-conditionals`). | `2 -> 28` / `2` takes the else branch; `else -> 0` / unmatched values take the first case's body | A case whose body equals the else body; a default no value reaches. For a String `when` the default site sends unmatched hashes to the first body, but a String whose hash matches a case and that fails its checks still reaches the else. A `when (c.ordinal)` on a plain class's own `ordinal()` method has no site from any operator. |
| `remove-negation` | `INEG`/`LNEG`/`FNEG`/`DNEG` is removed (it pops and pushes one value of the same width, so the stack is unchanged). The second of two adjacent identical negations (`-(-x)`) is not a site, since removing either gives the same mutant. Negative literals (`-5` is a constant), subtraction, `inv()` and an `operator fun unaryMinus` call are not sites. | `-a` / `a` (also for `Byte`/`Short`, widened to `Int` first) | `x` is zero; `Int.MIN_VALUE`/`Long.MIN_VALUE` (their negation is themselves); a value only used through `abs`, a square or `x == 0`; float `-0.0` vs `0.0` is told apart only by division, `toString` or boxed `equals` |
| `stdlib-swap` | An `INVOKESTATIC` on `kotlin/collections/CollectionsKt`, `kotlin/collections/ArraysKt`, `kotlin/sequences/SequencesKt` or `kotlin/text/StringsKt` is renamed to its partner, keeping owner and descriptor: `any`/`none`, `first`/`last`, `firstOrNull`/`lastOrNull`, `minOrThrow`/`maxOrThrow` (what `min()`/`max()` compile to), `minOrNull`/`maxOrNull`, `minWithOrThrow`/`maxWithOrThrow`, `minWithOrNull`/`maxWithOrNull`, `take`/`drop`, `sorted`/`sortedDescending`, both ways, plus the hidden pre-1.7 `min`/`max`/`minWith`/`maxWith` that old binaries call. In each of these owners every overload of one name has a twin with the same descriptor under the other (a test checks this against the stdlib the build runs on, and each pair was added in the same Kotlin release, so a missing twin, which would fail with a `NoSuchMethodError` counted as a kill, is not expected), so the stack is unchanged. A call taking a function type is a site only as `filter`/`filterNot` (on `Sequence` they are lazy, not inline). Out of scope because they never compile to a call: overloads taking a lambda (`any {}`/`all {}`/`none {}`, `first {}`/`last {}`, `minBy`/`maxBy` and their `OrNull` forms, `filter`/`filterNot` on collections, arrays and strings, `sortedBy`/`sortedByDescending`) are inline, so `any`/`all` has no site at all (`all` exists only with a predicate); `isEmpty`/`isNotEmpty` are `@InlineOnly` on collections, arrays and strings (a `Collection.isEmpty()` interface call is followed by a branch that `negate-conditionals` inverts). `Map` calls (`MapsKt`) are not sites. | `xs.first()` / `xs.last()`; `xs.take(2)` / `xs.drop(2)`; `xs.min()` / `xs.max()`; `seq.filter { p }` / `seq.filterNot { p }` | Collections with one element or all elements equal (`first`/`last`, `min`/`max`, `sorted`/`sortedDescending`); an empty collection for `take`/`drop` and `filter`/`filterNot` (both give an empty result) and `first`/`last` (both throw); `any`/`none` always return opposite values, so they are equivalent only when the result is unused; a result only used through its size when `take(n)` and `drop(n)` sizes happen to match (`n` is half the size). Shares each call instruction with `non-void-method-calls`, but the mutants differ (a renamed call vs a default value). |
| `extreme` | One site per mutable method, at its first line number (or first instruction without debug info). The whole body, its try-catch blocks and local variable table are replaced by a return of a default value: `RETURN` for `void`; `ICONST_0`/`LCONST_0`/`FCONST_0`/`DCONST_0` for primitives (false for `Z`); `LDC ""` for `String`; an empty value as in `empty-returns` for arrays and `java.util` `List`, `Set`, `Map`, `Collection`; `ALOAD 0` (`this`) for an instance method returning its own class (a builder); `ACONST_NULL` for any other reference type, suspend functions included. A body that is already exactly that return (`{}`, `= 0`, `= false`, `= ""`, `= null`, `= this`, `= emptyList()` and the other Kotlin or `Collections` empty factories, a zero-length array) is not a site. Bodies that only look trivial in source still are: `= Unit` compiles to a `GETSTATIC kotlin/Unit.INSTANCE` for a `Unit` return type, and a body that starts with a `checkNotNullParameter` call differs from the bare return, so both get a mutant. The `invokeSuspend` of the continuation class kotlinc generates for a suspend function (a `ContinuationImpl` or `RestrictedContinuationImpl` subclass) is not a site, since it only resumes the function; suspend lambdas and Kotlin 2 lambda bodies (`foo$lambda$0`) are sites. A surviving mutant marks the method as pseudo-tested: tests run it, but no assertion depends on what it does. | `fun total(xs: List<Int>): Int { log(xs); return xs.sum() }` / `fun total(xs: List<Int>): Int = 0` | Methods whose effect no caller can observe (logging, caches, metrics); the overlap with `return-vals`, `null-returns`, `empty-returns` and `false-returns` on a getter or other single-expression body without side effects (same behavior, different bytes, so both mutants are kept) |
| `strings` | A non-empty `LDC` String becomes `LDC ""`. A `makeConcatWithConstants` call (`StringConcatFactory`, Kotlin templates and `+` on JVM 9+ targets) has one site per recipe part, in order: a run of text is cut from the recipe; a value has its `\u0001` tag and descriptor argument removed and is popped (`POP`/`POP2` for `long`/`double`), the values pushed after it going through fresh locals and back. A `StringBuilder.append(...)` returning the builder (the `-Xstring-concat=inline` form for JVM 1.8 targets, and `buildString {}`) is replaced by pops of its arguments, so the builder stays on the stack. A literal is not a site when it feeds a concatenation directly (dropping that part is the same mutant), or when it is a key. Keys are any argument of the `kotlin/jvm/internal` null checks, lateinit checks, reification markers and `Intrinsics.areEqual` (parameter names, `==`, so also a two-branch String `when`; `Intrinsics.stringPlus` takes text and keeps its site), the receiver of `String.equals`/`equalsIgnoreCase`, and the first `String` or `Object` argument of: `String.equals`/`equalsIgnoreCase` (a String `when` with three or more branches); `Class.forName`/`getMethod`/`getDeclaredMethod`/`getField`/`getDeclaredField`/`getResource`/`getResourceAsStream`; `ClassLoader.loadClass`/`getResource`/`getResources`/`getResourceAsStream`; `System.getProperty`/`setProperty`/`clearProperty`/`getenv`; `Integer.getInteger`, `Long.getLong`, `Boolean.getBoolean`; `Enum.valueOf` and a static `valueOf(String)` returning its own class outside `java/lang` (`enumValueOf`, `Color.valueOf`); a `java.util` map's (`Map`, `HashMap`, `TreeMap`, `ConcurrentHashMap`, ...) `get`/`put`/`containsKey`/`getOrDefault`; Android `SharedPreferences.get*`/`contains`, `SharedPreferences.Editor.put*`/`remove`, `Bundle`/`BaseBundle` `get*`/`put*`/`containsKey`/`remove` and `Intent` `*Extra`. Other arguments of these calls (a default, a stored value) stay sites. The literal is followed along straight-line code to the call that takes it; a literal stored in a local first, or reaching its call through a branch (an elvis default), is a site. Annotation values are not code; a `const val` is inlined where it is used and is a site there. A recipe with `\u0002` constants (text holding a tag character) has no site; the plain `makeConcat` bootstrap is not handled. | `"saved $id"` / `"$id"` or `"saved "`; `"done"` / `""` | Text no test reads (logs, unasserted messages); a dropped value that is `""` at run time. Each `StringBuilder.append` is also a `non-void-method-calls` site (a null builder there, a different mutant). |
| `logical-connectives` | Two adjacent conditional jumps (`IFEQ` to `IF_ACMPNE`, `IFNULL`, `IFNONNULL`) whose second operand lies between them as straight-line code: loads, constants, field reads, arithmetic, comparisons, conversions and calls, with no jumped-to label, store, branch or return. In the `&&` shape both jumps leave for one label; the first is negated and sent to a new label after the second jump (`a && b` to `a \|\| b`). In the `\|\|` shape the first jumps to the label right after the second; it is negated and sent to the second's target (`a \|\| b` to `a && b`). The operand must push exactly the values its jump pops, so both edges reach their exit with the same stack. The chain is read as compiled: kotlinc tests an operand through its negation when that suits the layout, so the `a && b` of `a && b \|\| c` is the `\|\|` shape and reads `replace \|\| with &&`. Not sites: a pair with a jump, a jumped-to label or a store between it (a nested condition: `a && (b \|\| c)` has one site, for `b \|\| c`, and `(a \|\| b) && c` one, for `a \|\| b`; a ternary or `?:` operand; `a && run { n++; b }`), a range test `n in 1..9`, a `when` branch with several values (a switch, see `when-switch`) and jumps that share no exit. Any class, Kotlin or Java. | `if (a > 0 && b > 0)` / `if (a > 0 \|\| b > 0)`; `x \|\| y` / `x && y`; `a && b && c` has two sites: `(a \|\| b) && c` and `a && (b \|\| c)` | An operand that implies the other (`x > 5 && x > 0`) or equals it; operands without side effects whose values never differ in the tests. Inlined `@InlineOnly` bodies such as `isNullOrEmpty` are noise ([filters](#noise-filters)). The first jump is also read by `negate-conditionals`, `conditionals-boundary` and `null-safety`; their mutants differ (an opcode change, not a retarget). |
| `precondition-removal` | The `ATHROW` of an inlined `require`, `check`, `requireNotNull` or `checkNotNull` is the site: `NEW IllegalArgumentException` (`require`) or `IllegalStateException` (`check`), `DUP`, a message that is a stdlib default literal (`LDC "Failed requirement."`, `"Check failed."`, `"Required value was null."`) or the `toString()` of the local stored just before (`ASTORE n; NEW; DUP; ALOAD n; Object.toString; <init>(String); ATHROW`: the message lambda's result), reached by the nearest jump before the construction that targets the label after the `ATHROW`, with no way into the code between. That jump becomes pops for its operands and a `GOTO` to its target, so the condition always passes and the throw is unreachable. The `NotNull` forms (guard `IFNONNULL` after a `DUP`) go on with the value on the stack, null included. Not sites: a hand-written `throw`, `error(...)` and `x ?: error(...)` (the message is not a stored local), a message built with a branch (`"${a ?: b}"` in the lambda), constructors and `init` blocks (skipped for every operator, so `init { require(...) }` has none). A hand-written guard that builds the exception the same way, or throws a stdlib default message, is a site. | `require(n > 0)` / (check gone: `n` may be 0); `val o = requireNotNull(a.owner)` / `o` may be null | A precondition no test violates survives: that is its signal, not an equivalent mutant. Equivalent when the code after it fails the same way for the invalid value (`requireNotNull(s).length` already throws on null; only the exception type changes), or the invariant cannot break. |
| `constants` | An int or long constant (`ICONST_*`, `BIPUSH`, `SIPUSH`, `LDC` of an int, `LCONST_*`, `LDC` of a long) becomes its value plus one and minus one, encoded with the shortest instruction for the new value; two sites per constant (`5 -> 6`, `5 -> 4`, `5L -> 6L`). A constant is a site when the instruction that pops it, found along the code after it (through `GOTO`, so both arms of an `if` expression count), takes a number: an argument of a call whose parameter is `int`, `short`, `byte` or `long` (never `kotlin/jvm/internal/*`, kotlinc's plumbing), a `PUTFIELD`/`PUTSTATIC` of such a field, an `ISTORE`/`LSTORE`, an `IRETURN`/`LRETURN` of such a method, an operand of `+ - * / %`, of `LCMP` or of an ordering `IF_ICMP*`. A 0 or 1 is also an int that declares a Boolean, so it counts only where the consumer shows an int: an int argument, field or return, arithmetic, an ordering comparison, or a local the variable table types `I`, `S` or `B` (without debug info a stored 0 or 1 is not a site). `IF_ICMPEQ`/`IF_ICMPNE` against 0 or 1 is not. When the constant is the right operand of an ordering comparison (`a > c`, also through `LCMP`), the shift equal to the `conditionals-boundary` mutant (`a > c - 1` is `a >= c`) is not a site, so `a > 5` has one site, `5 -> 6`. Not sites: Boolean and char constants, array sizes and indexes, bit masks and shifts (`and`, `or`, `xor`, `shl`, `shr`, `ushr`), switch keys, float and double constants, a state machine's `label`, field initialisers and default parameter values (constructors, `<clinit>` and the synthetic `f$default` bridge are never mutated). | `a + 5` / `a + 6`, `a + 4`; `substring(1, 3)` / `substring(2, 3)`, `substring(0, 3)`; `toMillis(2L)` / `toMillis(3L)` | Capacities and limits no test reaches (`ArrayList(10)`, a retry count above what tests do); `a + 0` and `a * 1` shifted by their own identity; a comparison against a constant the tests never straddle. An equality (`a == 5`) or a constant on the left (`5 < a`) gives both shifts, and one of them repeats a boundary mutant by effect, not by bytes. |
| `delay-zero` | A static call on `kotlinx/coroutines/DelayKt` named `delay` or `delay-<hash>` (the `Duration` overload) with descriptor `(JLkotlin/coroutines/Continuation;)Ljava/lang/Object;` gets `DUP_X2`, `POP`, `POP2`, `LCONST_0`, `DUP2_X1`, `POP2` before it: the time under the continuation (two slots) is dropped and a zero takes its place, so no local is needed. The call stays and the coroutine still resumes after it; only the wait goes. `withTimeout` is not touched: shortening a time limit has no safe value (it turns a passing wait into a failure by timing, not by logic). | `delay(500)` / `delay(0)`; `delay(2.seconds)` / `delay(Duration.ZERO)` | Every delay no test measures, which is most of them; `delay(0)`. A test with virtual time (`runTest`) that reads `currentTime` or orders coroutines by their delays kills it. Claims the same call as `coroutine`; its skipped-call mutant has the same effect, since a delay of zero returns at once. |
| `flow` | **Since 0.8.0.** Needs kotlinx.coroutines 1.3 or later. A static call on `kotlinx/coroutines/flow/FlowKt` named `flatMapConcat` (descriptor `(Flow, Function2)Flow`) is renamed `flatMapLatest`, which has the same descriptor, so the stack is untouched. A `flatMapMerge(Flow, int, Function2)` call gets `SWAP`, `POP` before it (the concurrency under the lambda is dropped) and becomes `flatMapConcat`. Not sites: `flatMapLatest`, which kotlinc inlines (the caller holds a `transformLatest` call and a generated `Function3`, with no `flatMapLatest` call to rewrite); `flatMapMerge { }` with the default concurrency, which calls the `flatMapMerge$default` bridge; `collect` and `collectLatest`, whose arguments differ (the member `Flow.collect` takes a `FlowCollector`, `collectLatest` a lambda); a method of the same name in another class. | `flow.flatMapConcat { load(it) }` / `flow.flatMapLatest { load(it) }`; `flow.flatMapMerge(4) { load(it) }` / `flow.flatMapConcat { load(it) }` | A `flatMapMerge` with a concurrency of 1 is `flatMapConcat`; a `flatMapConcat` whose inner flows never suspend or whose source emits at most one value behaves like `flatMapLatest`. `flatMapMerge` to `flatMapConcat` can hang when an inner flow never completes (a hot flow or a `StateFlow`) and then ends as TIMEOUT, which counts as a kill. |

### Values already returned

A return-replacing operator (`null-returns`, `return-vals`, `empty-returns`, `true-returns`, `false-returns`) has no site at a return whose value is already its replacement, since that mutant would behave as the original. The value is followed back from the return along the only path that reaches it: past labels, line numbers and `NOP`s; through a forward `GOTO` that is the only way into the return's label (kotlinc `synchronized` and `try` expressions); past a `MONITOREXIT` of a loaded lock (javac `synchronized`); and from a local's load to its last store (javac and kotlinc `try`/`finally`, which store the value, run the finally body, then load it). A merge point (a jump or switch target, an exception handler), a parameter, an `IINC` and any other instruction end the walk, and the site stays: `if (a) 0L else 0L` still gives a `return-vals` mutant.

## Examples

Each entry shows the source-level meaning of one mutant. Details and edge cases are in the reference table above.

### `negate-conditionals`
```kotlin
if (a < b) take() else skip()   // mutant: if (a >= b) take() else skip()
```
Equivalent when both branches do the same thing.

### `arithmetic`
```kotlin
val t = a + b                   // mutant: a - b   (a * b to a / b, a % b to a * b)
```
Equivalent for `x + 0`, `x - 0`, `x * 1`, `x / 1`.

### `conditionals-boundary`
```kotlin
if (x >= 0) ok()                // mutant: if (x > 0) ok()
```
Equivalent when the equal case is unreachable (`i < n` with `i != n` guaranteed).

### `null-returns`
```kotlin
fun find(id: Int): User? = users[id]  // mutant: always returns null
```
Equivalent when callers never use the result. A non-null Kotlin return has no site here (see `empty-returns` for `String`).

### `return-vals`
```kotlin
fun total(): Int = sum          // mutant: fun total(): Int = 0
```
Equivalent when the value is already zero.

### `empty-returns`
```kotlin
fun items(): List<Item> = list  // mutant: returns an empty list (an empty array for arrays)
fun title(): String = name      // mutant: returns ""
```
Equivalent when callers never use the result or it is already empty.

### `true-returns`
```kotlin
fun positive(a: Int) = a > 0    // mutant: fun positive(a: Int) = true
```
Equivalent when the method already returns true on every path.

### `false-returns`
```kotlin
fun positive(a: Int) = a > 0    // mutant: fun positive(a: Int) = false
```
As `true-returns`, with false.

### `constructor-calls`
```kotlin
val b = Box(a)                  // mutant: val b = null
```
Equivalent for an effect-free constructor whose value is never used.

### `increments`
```kotlin
var i = 0; while (i < n) { i++ }   // mutant: i--   (i += 5 becomes i -= 5)
```
Equivalent when the counter is never read; a loop that no longer ends reports TIMEOUT.

### `void-method-calls`
```kotlin
log(x)                          // mutant: (call removed)
```
Equivalent for calls without observable effect (logging, caches, idempotent setters). Not sites: constructors, `super` calls, `Intrinsics` and other `kotlin/jvm/internal` calls, suspend and coroutine-builder calls (they return `Object`), and calls the log-only filter drops. Reports hint: no test depends on the side effect of this call.

### `non-void-method-calls`
```kotlin
val n = repo.count()            // mutant: val n = 0   (null for a nullable or Java object result)
```
Equivalent when the result is already zero or null, or only used by logging.

### `sealed-when`
```kotlin
when (s) { is Circle -> a; is Square -> b; else -> c }   // mutant: the Circle test is always false
```
Needs two type tests on the same subject (a lone `is` is not a site). Equivalent when no test reaches the branch or its body equals the else body.

### `null-safety`
```kotlin
val len = s?.length             // mutant: null branch flipped
```
Of the checks kotlinc inserts, only the uninitialized check of a `lateinit` read is a site: `!!`, non-null casts, platform-type results and parameters have none.

### `data-class-copy`
```kotlin
val q = p.copy(x = 1)           // mutant: val q = p   (arguments still evaluated)
```
Only a test that checks `q.x` kills it. Equivalent when the copy is unused or its new values equal the old ones.

### `coroutine`
```kotlin
val j = launch { work() }       // mutant: val j = null   (j.join() fails with an NPE; the call is BuildersKt.launch$default)
val n = fetch()                 // mutant: val n = null   (a suspend call completes at once)
```
`delay(...)` only changes timing; fire-and-forget `launch` that tests do not wait for is equivalent.

### `when-switch`
```kotlin
when (n) { 1 -> a; 2 -> b; else -> c }   // mutants: 1 goes to c; 2 goes to c; unmatched values go to a
```
Works the same for String constants. Equivalent when a case body equals the else body.
### `remove-negation`
```kotlin
val d = -delta                  // mutant: val d = delta
```
Equivalent when the value is zero or `MIN_VALUE`, or only its magnitude is used.

### `stdlib-swap`
```kotlin
val newest = posts.last()       // mutant: posts.first()   (also any/none, take/drop, min/max, sorted/sortedDescending)
```
Equivalent for one-element or all-equal collections. Lambda overloads (`any { }`, `filter { }` on a list, `minBy { }`) are inline and have no site.
### `extreme`
```kotlin
fun save(u: User): User { repo.put(u); return u }   // mutant: fun save(u: User): User = null
```
A survivor means the method is pseudo-tested: covered, but no assertion depends on its body. One mutant per method.

### `strings`
```kotlin
log.info("saved user $id")     // mutants: log.info("$id"), log.info("saved user ")
error("missing key")           // mutant: error("")
```
For code whose tests assert on log lines and messages: a survivor shows text no test checks. Equivalent when the text is never read.

### `logical-connectives`
```kotlin
if (user != null && user.active) open()   // mutant: if (user != null || user.active)
val ok = a || b                            // mutant: val ok = a && b
```
A survivor shows no test makes one operand decide alone (a true first operand with a false second, and the reverse). Equivalent when one operand implies the other.

### `precondition-removal`
```kotlin
require(amount > 0) { "amount must be positive" }   // mutant: the check is gone
val owner = requireNotNull(account.owner)           // mutant: owner may be null from here on
```
For code whose tests exercise rejected input: a survivor shows no test passes the value the precondition refuses. The `NotNull` mutants fail later with an NPE when the value is used, so they are killed by any test that reaches the null case at all.
### `constants`
```kotlin
if (retries > 3) giveUp()      // mutants: retries > 4 (a retry count of 3 is never exceeded)
val page = items.take(10)      // mutants: take(11), take(9)
```
A survivor is a number no test pins down (a limit, a size, a timeout). Equivalent when the value only sizes a buffer or is never reached.

### `delay-zero`
```kotlin
delay(500)                     // mutant: delay(0)   (the call stays, nothing waits)
```
Shows delays whose length no test depends on. Equivalent when the wait only paces a loop; the `coroutine` operator's skip of the same call has the same effect.

### `flow`
```kotlin
events.flatMapConcat { load(it) }      // mutant: flatMapLatest (an earlier load is cancelled by the next event)
events.flatMapMerge(4) { load(it) }    // mutant: flatMapConcat (loads run one after the other)
```
**Since 0.8.0.** A survivor shows no test depends on the order or the cancellation of the inner flows, which needs a source of several values and inner flows that suspend. Equivalent when the concurrency is 1, when the inner flows never suspend, or when the source emits one value. `flatMapLatest` calls are not mutated because kotlinc inlines them.

## Noise filters

Filters and skip rules recognise compiler-generated code only; user code is never filtered, except the log-only code below, which the user's own logger calls define, and the lambdas of Koin definitions ([Koin definitions](#skip-rules)). Site filters (`mutkt-asm/.../asm/filters`) run inside site enumeration, so discovery, mutation and coverage probes see the same list and an ordinal is an index into the filtered sites ([log-only](#log-only-code) sites are the exception: they are dropped but keep their ordinals, so a mutant id does not depend on `logFunctions`); skip rules (`SkipRules.kt`) leave a method or class without any site. Operators know about neither. Most rules work on the bytecode shape and need no debug info; the exceptions are noted. "Since" is the first release with the rule.

### Site filters

| Filter | What it skips | Since |
|---|---|---|
| `AssertionGuardFilter` | The guard of a Kotlin `assert` (`kotlin/_Assertions.ENABLED`) or Java `assert` (`$assertionsDisabled`, also kotlinc's `-Xassertions=jvm`), and the message and `AssertionError` of the block it guards. The asserted condition stays: test JVMs run with assertions on | 0.6.1 |
| `ComposeFilter` | In a method that takes an `androidx.compose.runtime.Composer`: `Composer` calls (groups, `changed`, `getSkipping`, tracing, `updateScope`), the `$changed`/`$default`/`$dirty` bit tests, the `remember` cache around the user's calculation, the trace strings, the group keys and trace numbers passed to `Composer` calls, the `$changed` and `$default` ints a call passes to a composable (the constants of `constants`) and the generated restart lambda. The user's branches, calls, default values and lambdas stay | 0.6.0 |
| `ContinuationFilter` | In a suspend function: the continuation prologue (`$completion instanceof ...`, the `label` tests); in the `invokeSuspend` of a named function's continuation: everything except the call | 0.6.0 |
| `SuspendMarkerFilter` | In a suspend function or `invokeSuspend`: the `COROUTINE_SUSPENDED` comparison and the return of the marker, and `return Unit.INSTANCE` in a suspend function declared to return `Unit` (not in a suspend lambda: its type is in the class signature). Mutating them made the state machine spin | 0.6.0 |
| `LogOnlyFilter` | Code that only serves logging, around a call of a listed logger (see [Log-only code](#log-only-code)). Needs debug info for the inline helper's lambda only | 0.7.0 |
| `ResumeMessageFilter` | The `call to 'resume' before 'invoke' with coroutine` message kotlinc throws for an unreachable state | 0.6.0 |
| `UnlinedFilter` | In a method that has line numbers, the instructions before the first one: kotlinc builds the continuation of a suspend function there, and a report could only point such a mutant at line 1. A method without any line number (compiled without debug info) is left alone. Needs debug info | 0.7.0 |
| `InlinedBodyFilter` | Instructions of a library inline function body copied into a caller (innermost `$i$f$name` marker whose line the SMAP does not map to a file of the project); lambdas the user passed (`$i$a$`) stay, and so does the copy of an inline function the project declares (see [Inline functions of the project](#inline-functions-of-the-project)). Since 0.6.1 also the iterator loop around the lambda of `find`, `findLast`, `repeat`, `firstNotNullOf`, `firstNotNullOfOrNull`, `sumOf`, `maxOf`, `minOf` (`@InlineOnly` bodies without marker; matched by name, with the JVM variants `sumOfInt`, `sumOfLong`, `maxOfDouble` and the like, so `minOfOrNull`, `maxOfOrNull` and the `With` forms are not filtered and their loop tests stay sites); scope functions are not on that list. What stays, for a `List` receiver (`InlineOnlyLoopsTest`): with `find`, `repeat`, `sumOf` and `firstNotNullOfOrNull` only the lambda's sites (the loop's own tests and its `iterator()`, `hasNext()` and `next()` calls are noise; the `iterator()` call is recognised with the cast to `Iterable` kotlinc writes for a list); `firstNotNullOf` also keeps the null test of its result and the message of the exception it throws after the loop; `findLast` keeps its `size()` and `listIterator(int)` calls before the loop; `maxOf` and `minOf` keep what runs before the loop, the `iterator()`, `hasNext()` and `next()` calls and the `hasNext()` test, and the copy of the lambda that runs on the first element, so the lambda has two copies and both are sites. Not filtered: the `entrySet()` and `iterator()` calls of a `Map` receiver. Needs debug info | 0.4.0 |
| `InlineOnlyIdioms` | The copied body of an `@InlineOnly` standard library function, which has no `$i$f$` marker and no SMAP range, recognised by its exact bytecode and by what hand-written code never leaves: the receiver spilled to a local the source never names and read on the same line, or the line number kotlinc repeats after an inlined expression (a project inline function's copy sits on its own SMAP line, so it keeps its sites). Dropped: the `length()`, `isEmpty()` or `isBlank()` call, its jump and the boolean constants of `isEmpty`, `isNotEmpty`, `isBlank`, `isNotBlank`, `isNullOrEmpty`, `isNullOrBlank` (with the null guard); the `isFailure` or `exceptionOrNull` test of `Result.getOrNull`, `getOrElse` and `getOrDefault`, and the calls `Result.constructor-impl`, `createFailure` and `throwOnFailure`; the jump that re-tests the lambda's boolean in `takeIf`/`takeUnless`; the emptiness test and the jump over the lambda in `ifEmpty`/`ifBlank`; the bounds check of `List.getOrElse`; the range check of `Char(Int)`. The user's own `if` on the result (also `if (runCatching { }.isFailure)`), the lambda's code, and the `Collection.isEmpty()` or `length` a project calls itself stay. A lambda's value the user wrote (`takeIf { it.length > 0 }`) stays. Not covered: `require`/`check` (see [known gaps](#known-gaps)), `Map.getOrElse`, `orEmpty`, `use` (its `closeFinally` stays a site), `Array.ifEmpty`, `ReentrantReadWriteLock.write`, `measureTime`. The shapes are those of Kotlin 2.x; another compiler may leave the sites in | 0.7.0 |
| `InlinedClassFilter` | In a regenerated `Caller$f$$inlined$g$1` class: everything outside the lambdas the caller passed to `g`, a lambda the template declares itself included. Needs debug info | 0.4.0 |
| `InlinedFinallyFilter` | The copies of a `finally` body on the normal path and every `return`/`break`/`continue` exit: the first copy keeps the site, and its mutant changes every path. `use {}` is grouped too. When the copies differ, nothing is grouped. That includes copies in which kotlinc folded a condition it knows on one path (`if (changed)` in a `finally` after `changed = scan()` is false on the catch and exception paths): each copy keeps its own mutants, those of a path no test takes are NoCoverage, and they are not merged because two copies can keep different calls of the same line | 0.4.0 |
| `StringWhenFilter` | The `hashCode()` and `equals` plumbing of a `when` on a String with at least three branches; a user `when (s.hashCode())` stays | 0.4.0 |
| `WhenMappingsFilter` | The `ordinal()` call behind `$WhenMappings.$EnumSwitchMapping$n` (an enum `when`); the switch and branches stay | 0.4.0 |

### Skip rules

| Rule | What it skips | Since |
|---|---|---|
| Compiler plumbing | Synthetic, bridge, abstract and native methods, constructors, static initializers; the class of a SAM adapter (`Caller$sam$Iface$0`); the `create` and `invoke` of a suspend lambda when they have no line number | 0.4.0 (SAM adapters 0.6.0, suspend lambdas 0.7.0) |
| Property accessors | A getter or setter whose whole body reads or writes the field it is named after (`getLabel` of `label`, `isOpen`, `setOpen`, `getSize-<hash>` of a value-class property, `getName$main` of an internal one), which is every accessor of a constructor property and of an initialised one, in data classes too; the accessors of a delegated property (the `getX`/`setX` that reads its `$delegate` field: `by lazy`, `by mutableStateOf`, `by observable`; any other method touching the field stays); and the static `fn$lambda$N(delegate)` kotlinc extracts for a local delegated property (`by remember { mutableStateOf(false) }`; a lambda of yours such as `{ expanded = false }` calls that accessor and keeps its sites). A getter that computes something (`get() = n + 1`) or returns another field (`val items get() = _items`) stays, and so does a method named after no field (`fun name() = label`). Only in classes with `kotlin.Metadata`. No debug info needed | 0.7.0 |
| `DefaultImpls` bridges | In `B$DefaultImpls`, the static forwarder without a line number that kotlinc writes for a default member `B` inherits: to `B.access$f$jd`, or, with `-Xjvm-default=disable` (the default before Kotlin 2.2), to `A$DefaultImpls.f` of the interface that declares it (a mutant of it could only be reported at line 1). The forwarders of the members an interface declares itself have its line and stay. A generic default inherited with a concrete type argument (`interface IntGen : Gen<Int>`) is covered, its casts and boxing ignored. Needs line numbers: without debug info a default that only calls the same-named method of another interface cannot be told from the copy and is skipped as well | 0.7.0 |
| User inline functions | The body of a user-defined inline function where it is declared (`isInlineFunctionOriginal`: its own `$i$f$name` marker runs to the end of the body). Its copies in callers are mutated (see [Inline functions of the project](#inline-functions-of-the-project)). Needs debug info | 0.4.0 (copies mutated 0.7.0) |
| Inline templates | Objects and lambdas declared in a user-defined inline function (`SourceKt$fn$1`, copied into callers as `Caller$f$$inlined$fn$1`): the template runs only where the inline body runs. Needs the outer class's debug info | 0.6.1 |
| Data classes | `equals`, `hashCode`, `toString`, `componentN`, `copy` kotlinc generates (no line number), under their mangled names too (`component1-<hash>`, `copy$main`, `component1-<hash>$main`); the user's own overrides stay. Needs line numbers in the class | 0.4.0 |
| Value classes | `equals-impl`, `equals-impl0`, `hashCode-impl`, `toString-impl`, `box-impl`, `unbox-impl`; `constructor-impl` only without line numbers (no `init` block) | 0.6.0 (`constructor-impl` 0.6.1) |
| Enums | `values()`, `valueOf(String)`, `getEntries()` in any enum class, recognised by name, descriptor and body (javac gives them the enum's line); user methods, overloads such as `values(int)` and constant bodies stay | 0.6.0 (javac enums 0.6.1) |
| Delegation forwarders | Members forwarding an interface implemented `by` a delegate (`class Q : StateFlow<T> by state`), also a class, object or companion delegate; an override you write stays | 0.6.1 |
| `@JvmStatic` forwarders | The static method of the outer class that only reads its companion field, passes its parameters to the companion's method of the same name and returns (`@JvmStatic fun f` and accessors in a `companion object`); the companion's method stays. An `object`'s `@JvmStatic` function is one static method with the code and stays. Recognised by shape, with or without the line kotlinc may put on the return | 0.6.1 |
| `@JvmOverloads` overloads | The overloads that call the `f$default` bridge, also with null checks of non-null parameters; the method with every parameter stays | 0.6.1 |
| `DefaultImpls` forwarders | The forwarder to `I$DefaultImpls` in a class implementing an interface compiled without `-Xjvm-default`, for compilers that do not mark it as a bridge (kotlinc 2.4 does) | 0.6.1 |
| Callable references | The class kotlinc writes for `::f`, `x::f`, `::X` and property references (`FunctionReference`, `PropertyReference`, ...), and the `caller$name` forwarder kotlinc 2.4 writes for a reference converted to a Java SAM interface. The referenced member and the lambdas stay, also a lambda with a forwarder's body. The forwarder's locals are only `<this>`, `p0`, `p1`, ..., so a local function that only passes its parameters to a function of its own name (`fun validate(x: X) = v.validate(x)` inside `outer`, compiled to `outer$validate`) stays mutated: its locals carry the user's names. The rule is the same when the referenced member is in a dependency or the JDK (`Callable<String>::call`, `SpanExporter::export`): the reference holds no code of yours, so no mutant stands in for it, and its sites are counted under `generated classes` or `forwarders` | 0.6.1 |
| SAM wrappers | The static `f$lambda$N` wrapper kotlinc writes for a function value converted to a Java functional interface (`Comparator.comparingInt { ... }`, `Supplier<String>(f)`); the lambda body stays. The wrapper may return a primitive, `void` or an object (`Supplier<String>(f)`, `stream.map(f)`: kotlinc casts the result of `invoke`); it only forwards, and what it does after the call is a cast, unboxing or a pop (not `String.valueOf`, a concatenation or any other call). A Kotlin `fun interface` gets no wrapper: kotlinc writes a `Caller$sam$Iface$0` adapter class, skipped under Compiler plumbing. The wrapper's locals, when it has any, are `$tmp0` (the function value) and `p0`, `p1`, ..., so a user lambda that captures a function value and only calls it (`IntUnaryOperator { x -> f(x) }`, compiled to `capture$lambda$0(Lkotlin/jvm/functions/Function1;I)I`, locals `$f` and `x`) stays mutated, as does one that takes it as a parameter (`{ f: (Int) -> Int, x: Int -> f(x) }`: kotlinc checks that parameter for null first) | 0.6.1 |
| kotlinx.serialization | The `X$$serializer` class and the `serializer(...)` / `generatedSerializer` accessors of a `@Serializable` class's companion; the synthetic `...$annotationImpl$Tag$0` classes (an annotation the plugin instantiates for a descriptor, also nested in `X$$serializer`); the `write_Self$lambda$N` copy of a default value's lambda (the one in the constructor, `_init_$lambda$N`, stays). User-written serializers and members stay | 0.6.1 (annotation classes and lambda copies 0.7.0) |
| kotlin-parcelize | The `X$Creator` class of a `@Parcelize` class and its `writeToParcel` and `describeContents`. Hand-written creators, `Parceler` companions and a `describeContents` you override stay | 0.6.1 |
| Koin definitions | The lambda passed to Koin's `single`, `factory`, `scoped`, `viewModel` or `worker`: the private `$lambda` method kotlinc 2 writes (also when it captures values), or the `invoke` of the `Lambda` subclass kotlinc 1.x writes, recognised by its last two parameter types `org.koin.core.scope.Scope` and `org.koin.core.parameter.ParametersHolder`, since the inline registration call is no longer in the caller. Only the definition lambda: the rest of the `module { }` block, lambdas nested in the definition and your own function taking other types stay. A definition that calls code of yours keeps that code's sites; the lambda itself only wires and no test names it, so its mutants were NO_COVERAGE. Koin 3 and 4 (`ParametersHolder`) only | 0.8.0 |
| Generated sources | Classes compiled from sources under `build/generated` (KSP, kapt, AGP: Room's `_Impl`, Moshi adapters) or `build/generated-src` (the antlr and jooq plugins), and classes whose `SourceFile` names no file of the module (the Koin compiler plugin's `...ModuleModule`), through the `<generated>` entry of `excludedClasses` (see [dsl.md](dsl.md)) | 0.6.0 (`generated-src` and sourceless classes 0.7.0) |

Limits of the rules:

- Koin definitions are user code, skipped on purpose: `checkModules`, `verify()` and `KoinTest` `get()`/`inject()` do run a definition, so logic written inline in one (`if (BuildConfig.DEBUG) Fake() else Real()`) that a test covers would have produced a survivor, and that survivor is now hidden. The spike behind the rule found 149 mutants in 10 of 220 repositories, all NO_COVERAGE and none of 20 sampled useful, which is why the trade was taken. Keep such logic in a function of its own, which stays mutated.
- Without debug info (no local variable table) the forwarder and the wrapper are recognised by shape alone: a local function that only passes its parameters to a function of its own name, and a lambda that captures a function value and only calls it, are skipped; so is a user lambda that only takes a function value as a parameter and calls it when `-Xno-param-assertions` removes its null check. An override that only calls `super.f()` in a `DefaultImpls` class has the forwarder's shape and is skipped.
- A wrapper that null-checks its parameters (`Function<String, String>(f)`: kotlinc checks the non-null ones) is not recognised and stays mutated.
- Not covered by the callable-reference rules: a constructor or property reference converted to a Java SAM, and `-Xsam-conversions=class`.
- The accessor of `@Serializable(with = S::class)` has the body a user would write and stays mutated; a user `serializer()` that builds a `SealedClassSerializer` is skipped.
- A `final override fun describeContents()` in a `@Parcelize` class is skipped, and without debug info so is a hand-written `$Creator` class.
- Delegation: a value class implementing an interface `by` its property forwards through static `-impl` methods that do not match the shape and stay mutated. The static overloads of a `@JvmStatic @JvmOverloads` companion function stay mutated too.
- Data-class, delegation and `@JvmOverloads` rules need line numbers in some method of a Kotlin class (`@kotlin.Metadata`); without debug info nothing is recognised.
- Java callers and function references of inline functions are not mutation-tested: a `::inlineFn` reference compiles to a class whose `invoke` holds a copy of the body, skipped with the other reference classes.
- Not rules, because nothing needs one: `$default` bridges, the `$WhenMappings` class, `Intrinsics.areEqual` and `throwUninitializedPropertyAccessException` (`kotlin/jvm/internal/*` calls are no call-operator sites; `null-safety` removes only the `lateinit` throw).

### Skipped-site counts

The summary, the Markdown report and the JSON `config.skipped` count the sites each rule left out, so a change of the score can be traced to the rule behind it: `Skipped as noise: 16 SAM wrappers, 4 forwarders` (only rules with sites, the largest first). A count is per site and per enabled operator: the sites the operators would have found in the skipped method or instruction, past the other filters; a site on two filters is counted under the first. Sites of a method or class suppressed with `@SuppressMutations` are not counted, and neither are those of a class that [`since`](dsl.md#changed-classes-only) or a [replay](dsl.md#replaying-mutants) left out. Log-only sites are in the JSON under `log-only` and on the score line (`12 log-only sites skipped, not scored`), not repeated in the summary line.

| Name | Rules |
|---|---|
| `assertion guards` | `AssertionGuardFilter` |
| `Compose plumbing` | `ComposeFilter` |
| `coroutine plumbing` | `ContinuationFilter`, `SuspendMarkerFilter`, `ResumeMessageFilter` |
| `inlined bodies` | `InlinedBodyFilter`, `InlinedClassFilter`, `InlineOnlyIdioms` |
| `finally copies` | `InlinedFinallyFilter` |
| `when plumbing` | `StringWhenFilter`, `WhenMappingsFilter` |
| `log-only` | `LogOnlyFilter` |
| `data class members` | Data classes, value classes |
| `enum members` | Enums |
| `forwarders` | Delegation, `@JvmStatic`, `@JvmOverloads`, `DefaultImpls` and callable-reference forwarders |
| `property accessors` | Getters and setters of a field, accessors of a delegated property |
| `unlined code` | `UnlinedFilter` |
| `SAM wrappers` | SAM wrappers |
| `plugin members` | kotlinx.serialization accessors, kotlin-parcelize members |
| `Koin definitions` | Koin definition lambdas |
| `generated classes` | SAM adapters, callable-reference classes, serializer and `Creator` classes |
| `inline functions` | User inline functions |
| `inline templates` | Inline templates |

Not counted: synthetic, bridge, abstract and native methods, constructors and static initializers (compiler plumbing), code compiled from generated sources, and sites on code inlined from outside the project.

### Log-only code

Mutants that only change what is logged survive for tests that do not assert on log output, and hide the survivors that matter. `LogOnlyFilter` drops the sites of three shapes, each tied to a call of a listed logger. The list is the defaults (`org.slf4j.Logger` and `mu.KLogger`/`io.github.oshai.kotlinlogging.KLogger` `trace`..`error`, `android.util.Log` and `timber.log.Timber` `v`..`wtf`, `java.util.logging.Logger` levels and `log`) plus the `logFunctions` entries of [dsl.md](dsl.md): `pkg.Class` for every method or `pkg.Class#method` (an entry ending in `#` fails the run). The call's owner is matched exactly, so a logger held as a subtype needs its own entry.

| Shape | Dropped | Example |
|---|---|---|
| Message lambda | Every site in a private lambda whose every reference is the last argument of a listed call, and whose body is pure (below) | `log.info { "saved $id" }` |
| Inline helper lambda | Every site in the lambda passed to an inline function that the user listed with a method (`pkg.Class#name`), matched by the function's name alone (it is all the inline marker records); a default name never matches, so a project's `inline fun log(block)` keeps its sites. The lambda must be pure and store to no local, since its locals are the caller's | `audit { "saved $id" }` with `com.example.LogKt#audit` listed |
| Guard | The conditional jump over a block that is pure, ends in a listed call and falls through, and the sites in the block | `if (x < 0) log.warn("negative " + x)`, `if (log.isDebugEnabled) log.debug("x", x)` |

Pure means the code only builds the message and makes listed calls. Allowed: constants, loads, field reads (also through the `access$getName$p` accessor kotlinc adds when a class reads a private property, such as a top-level `private val log`; a custom getter stays a call), arithmetic but division and remainder, comparisons, jumps inside the code, string concatenation (`invokedynamic`, or a `StringBuilder` the code creates itself), `valueOf` and `toString` of `String` and the boxes (boxing, `Integer.toString`), `toString()` of a loaded local or field, and a new array that the code fills for a varargs call (kotlinc spills it to a temporary local, so the guard may store it to a local no variable of the method uses, which needs debug info). Everything else keeps the sites: any other call (a getter such as `counter.getAndIncrement()` or a user `getNext()` included, `Integer.parseInt`, a `size()`), `append` on a builder the code did not create, a cast, `throw`, a store to a field (`PUTFIELD`, `PUTSTATIC`, a captured `var`'s box), to an element of an array the code did not create (`errs[0] = x`), or to a variable. A lambda's own locals may be stored, and it may return, but not have an exception handler. Where the code has jumps (a ternary or elvis in the message) the stack is not followed, so there a `StringBuilder`, a varargs array and `toString()` are not accepted.

A getter is a call like any other, also in a message such as `log.info { "stopped: ${this.stopReason}" }`: its name promises nothing (`getAndIncrement()` on an atomic changes state, and a getter can count, cache or load), and for a library or Android class the body that runs is not there to check. To skip one you know is harmless, list it in `logFunctions` with the class the call is made on, which for an inherited getter is the receiver's class and not the declaring one: `com.example.SyncWorker#getStopReason`. A listed getter counts as a logger everywhere, so a guard that ends in it is dropped too.

Kept: a lambda that is also stored or passed on (`val f = { ... }; log.info(f); f()`) or passed to an unlisted function; a guard whose block also does something else (`count++`, `errs[0] = x`), has an `else`, or calls other code (`log.warn("n=" + compute())`); the logger call outside a guard (its `void-method-calls` mutant stays). Also kept: the guards of a logging facade method, a void method whose only effects are guarded log calls (`fun d(tag: String, msg: String) { if (level == LogLevel.DEBUG) Log.d(tag, msg) }`, also with `listOf(DEBUG, WARN).contains(level)` or several guards for several levels). There the guarded call is what the method does and the gate is its behaviour, so a test that asserts the suppression kills the mutant; a guard in a method that also writes a field or an array, throws, calls other code, drops or stores a call result, or returns a value is still dropped. The task counts the dropped sites, as sites of every operator, in the summary (`12 log-only sites skipped, not scored`) and in the JSON `config.logOnlySkipped`. Limits: lambdas compiled to classes (`-Xlambdas=class`, or Kotlin before 2.0 without `-Xlambdas=indy`) are not seen; the inline helper shape needs debug info. There is no opt-out of the defaults.

### Inline functions of the project

kotlinc copies the body of an `inline fun` into every caller. MutKt does not mutate the function's own method, which only the callers' copies exercise, and mutates each copy: `inline fun clampTo(x: Int, max: Int) = if (x > max) max else x` called from two places gives each caller a `negate-conditionals` mutant at the line of `clampTo`, one per copy, so a test must pin the function through each caller that matters. A mutant changes one copy only; the others and the function itself run unmutated, and ids stay unique (method descriptor and ordinal in the caller, as for any site). A copy is the project's, not a library's, when its lines map through the SMAP to a file whose class is the caller's or one of the analysed classes, so a function declared in another file or class of the module is told from the standard library's (`_Collections.kt`, `Standard.kt`, ...), whose bodies stay noise. The mutant is reported at the function's own line when the function is in the caller's file; for a function in another file it is reported at the call, in the caller's file (a report finds a mutant's file from its class's package and the file name, so it cannot name a file of another package), at the line read from the `KotlinDebug` stratum, and without a line when that is missing. Limits: a function with no caller among the analysed classes has no mutant; a function from another module (a dependency, or a project module that is not analysed) counts as a library; a call in a class compiled without an SMAP or debug info keeps the copy as noise; the object a function regenerates in the caller (`Caller$f$$inlined$g$1`, from a `crossinline` lambda or an object that captures one) keeps only the lambdas the caller passed; a branch kotlinc folds away because the argument is a constant (`filterUpTo(3)` with `if (n > 0)`) has no site; a Java caller and a `::inlineFn` reference run code that is not mutated (see [known gaps](#known-gaps)).

`@SuppressMutations` on the function, or on its class, applies to the copies too (since 0.7.0), so does it on a function around a lambda written in it. A copy does not say which overload it came from, so an annotation on one `inline fun f` covers the copies of every `f` of that class. A copy in a class without a local variable table (no `$i$f$` marker to name the function) is neither grouped nor suppressed.

**Grouping in reports** (since 0.7.0). The copies of one site (the same class, function, line, operator and change) are one entry in the console summary and the Markdown page, under the function's file and at its line, when a run has more than one of them: `clampTo line 12, negate-conditionals: survived in 2 of 5 calls (Cart.sum, Shop.total)`, one call per mutant (overloads written on the same line cannot be told apart and group together), the callers of the surviving copies named (`x2` for two calls in one method, three at most). The HTML report lists every copy where it is mutated and ends the reason of each surviving one with that line, `Inline function clampTo line 12, ...`. Only the text is grouped: the score counts every copy as a mutant of its own, and the JSON, SARIF, GitHub annotations and survivor baseline list each copy. Grouping needs debug info.

### Where inlined code is reported

Inlined code is located through the class's SMAP (the Kotlin stratum of its `SourceDebugExtension`). kotlinc numbers lines it inlines from another file after the class's own and maps each range back to its file and line; a mutant is reported at that file and line. A site on a line mapped to a class that is neither the caller's outermost class nor one of the analysed classes (a library) is a copy and dropped; a line mapped to an analysed class is reported at the function's line (same file) or at the call (another file, see [Inline functions of the project](#inline-functions-of-the-project)). This matters for the classes kotlinc regenerates for a `Flow` `map`/`filter`/`combine` (`Caller$f$$inlined$map$1$2`), whose `SourceFile` is the library's (`Emitters.kt`): the library plumbing is dropped and the user's lambda is reported at its line in the caller's file. A site there whose line maps nowhere has neither file nor line. A class without an SMAP keeps its `SourceFile` and lines. An SMAP line that cannot be read fails the run with a message naming the class. The line `-1`, which kotlinc writes for an inlined call it gave no line number (for example in the `@JvmOverloads` overload of an inline function, Kotlin 2.1 to 2.4.0), is not one of them: a mutant located at such a call has the file and no line.

A `return` out of an inlined block (`synchronized`, `withLock`, `use`, also nested) is compiled to a store of the value, the exit code of the block and a return, and kotlinc gives that return the line of the block's call. Such a mutant is reported where the returned value is written.

### Generated code on the e2e corpus

All 4891 mutants of the v0.5.0 release gate (10 e2e repos, default operators), classified by matching each mutant to its instruction in the compiled classes. Statuses are Killed / Survived / NoCoverage / Timeout before the change.

| Shape | Mutants (K / S / NC / T) | Rule | Removed |
|---|---|---|---|
| `COROUTINE_SUSPENDED` comparison | 152 (21 / 8 / 75 / 48) | `SuspendMarkerFilter` | 152 |
| Return of the `COROUTINE_SUSPENDED` marker | 86 (5 / 1 / 80 / 0) | `SuspendMarkerFilter` | 86 |
| `return Unit.INSTANCE` in a suspend lambda's `invokeSuspend` | 55 (0 / 16 / 39 / 0) | kept: the declared return type is in the class signature, which a filter does not see (a Unit suspend function's return is removed, but had no site on the corpus) | 0 |
| Continuation prologue (`instanceof`, `label` test, `label` clear) | 78 (20 / 1 / 56 / 1) | `ContinuationFilter` | 78 |
| `invokeSuspend` of a named function's continuation | 28 (1 / 0 / 27 / 0) | `ContinuationFilter` | 28 |
| Enum `values`, `valueOf`, `getEntries` | 57 (7 / 0 / 50 / 0) | skip rule | 57 |
| SAM adapter `equals`, `hashCode`, `getFunctionDelegate` | 36 (0 / 0 / 36 / 0) | skip rule | 36 |
| Value class `equals-impl`, `hashCode-impl`, `constructor-impl` | 4 (3 / 1 / 0 / 0) | kept at the time; the `-impl` statics other than `constructor-impl` are skipped since (skip rule, which also covers `box-impl`/`unbox-impl`), since they were most value-class survivors, and so is a `constructor-impl` without line numbers (no `init` block) | 0 at the time |
| Callable-reference classes | 36 (19 / 0 / 17 / 0) | kept at the time (user-written reference); skipped since (skip rule), as their methods only forward to the referenced member | 0 at the time |
| `$default` bridges, data class members, `access$` accessors, `$$delegatedProperties`, lateinit checks, `NoWhenBranchMatchedException` throws | 0 | already skipped (synthetic, `<clinit>`, data member rule) or no site of a default operator | 0 |
| Compose compiler plugin code in `@Composable` methods (`$changed` masks, `isTraceInProgress`, `getSkipping`, `remember`) | 824 (0 / 0 / 824 / 0) | `ComposeFilter` (added after this measurement) | architecture-samples `:app`: 981 → 180 mutants, score 8.4% → 45.6% (2026-11-28) |
| KSP/kapt-generated sources (Room `_Impl`, Moshi `JsonAdapter`) | 238 (42 / 75 / 121 / 0) | kept at the time; skipped by default since 0.6.0 (`<generated>`, see [dsl.md](dsl.md)) | 0 at the time |

Removed 437 of 4891 mutants: Killed 1322 to 1268, Survived 331 to 321, NoCoverage 3161 to 2837, Timeout 77 to 28.

## Known gaps

- **Boolean values in suspend functions.** kotlinc reads a `Boolean` local of a suspend function as `if (v) true else false` where it is used as a value (`Settings(amoled = amoled)`), so `negate-conditionals` reports `ifeq -> ifne` on a line with no condition. The mutant is not equivalent: it passes the opposite value, so a test that checks the value kills it. It is not skipped, because `if (v) 1 else 0`, which is user code, compiles to the same bytecode.
- **Getters that compute.** Only an accessor that does nothing but read or write its field is skipped (Property accessors above). A getter with a body of its own (`get() = n + 1`, `get() = _items`) keeps its return mutants, which survive when no test reads it with a value that tells the mutants apart.
- **`require` and `check` re-test (`@InlineOnly`).** kotlinc copies the body of a standard library function marked `@InlineOnly` into the caller with the caller's line numbers, without an SMAP range and without a `$i$f$` marker. `InlineOnlyIdioms` drops the shapes it can recognise exactly (listed under Noise filters); the others stay sites on the caller's line: the `IFEQ`/`IFNE` with which `require` and `check` re-test the condition they receive (negating it behaves like negating the user's condition, so the two mutants are killed or survive together), `Map.getOrElse`, `orEmpty`, `repeat`-like helpers not on the loop list and `measureTime`. Library inline functions without `@InlineOnly` (`map`, `first`, `filter`, `any`, ...) are marked and dropped, and a library function that is not inline (`coerceIn`) is a call the user wrote and stays.
- **Inline functions of another module.** A copy of a function declared in a module that is not analysed counts as a library's and is not mutated, and the declaring module skips the function's own method: a module whose inline functions have no caller in it gets no mutant for them. Workaround: call the function from a non-inline function of its own module and test that, or declare it without `inline` where performance allows.
- **Java callers and `::` references of inline functions.** Java calls the function's own method, and `::inlineFn` compiles to a class holding a copy of the body; neither is mutated, so a function used only that way has no mutant. Workaround: add a non-inline Kotlin wrapper (`fun clamp(x: Int) = clampTo(x, MAX)`), use it from Java and in place of the reference, and test through it.


## Suppression

`@SuppressMutations(operators = [...], reason = "...")` on a class or function skips mutants: no `operators` means all, otherwise only the listed ids. Names are checked against every operator, enabled or not, so a suppression for a disabled operator is valid; an unknown name fails the run and lists all valid ids.
Class and function suppression are unioned. Nested, inner, companion and anonymous classes inherit from the enclosing class, and anonymous classes also from the enclosing function. Class filters never change this: suppressions are read from every class on the input, so targeting only `Outer$Inner` still honors `Outer`'s annotation.
A function's lambda bodies (`f$lambda$N`) are suppressed with it; they match by name, so every overload named `f` covers them. A function's own annotation matches name and descriptor.
An inline function is mutated only in its callers' copies, which the annotation on it covers too ([Inline functions of the project](#inline-functions-of-the-project)).
Limits: property accessors are suppressed only through their class.

### Ignoring a line

A comment at the end of a line of a Kotlin file leaves that line's mutants out of the run, without an annotation or a dependency:

```kotlin
val key = base * 1 // mutkt:ignore
val total = price * qty // mutkt:ignore(arithmetic)
val size = items.size + 0 // mutkt:ignore(arithmetic, return-vals: the offset keeps the call sites uniform)
val id = count + 1 // mutkt:ignore(: reason without naming an operator)
```

- **Syntax.** `// mutkt:ignore`, optionally followed by parentheses, and nothing after them (trailing spaces are fine). Inside the parentheses, the text before the first `:` is a comma-separated list of operator ids (empty means every operator), and the text after it is a free-text reason, which may contain parentheses (the list ends at the last `)` of the line); without a `:` all of it is the list. Ids are checked against every operator, enabled or not, so one for a disabled operator is valid; an unknown id fails the run with `mutkt:ignore at File.kt:42 names unknown operator 'x'` and lists the valid ids. A comment that starts `// mutkt:ignore` but is not of this form (`// mutkt:ignore: reason`, `// mutkt:ignore arithmetic`, text after the parentheses) is not read and warns with `mutkt:ignore at File.kt:42 is not read` and the accepted syntax.
- **Scope.** The mutants whose line is that line, of the operators it names. Ignored mutants are not run and are in no count or score; the summary and the Markdown report say `Ignored by comment: N` (only when N is above 0; with the [exclusion file](#exclusion-file) too, `Ignored: N by comment, M by exclusion file`), and the [JSON report](json-schema.md) lists each with `"status": "Ignored"` and the reason as `statusReason`. Mutant ids, the [history](dsl.md#result-history) and the [survivor baseline](dsl.md#survivor-baseline) are not affected. Only the files of the classes the run targets are read (so `targetClasses`, `since` and the class filters apply), and a [replay](dsl.md#replaying-mutants) by id still runs a mutant whose line carries a comment.
- **Which line.** The one the report shows for the mutant, which is where the compiler put the bytecode, not necessarily where the operator is written. In a multi-line expression (`a +` then `b` on the next line) the arithmetic mutant is on the line of `a +` and the return mutant on the last line, so put the comment on the line the report names. A mutant in a copy of a project `inline` function is on the line of the call, so a comment on the call ignores the copy as well.
- **Stale comments.** A comment none of whose operators has a site on its line warns with `mutkt:ignore at File.kt:42 matches no mutation site`, so a comment does not outlive the code it excused; sites are counted before `excludedMethods`, so a comment in an excluded method does not warn, but code a noise filter or `@SuppressMutations` skips has no site and does. A comment that names only operators the run does not enable gives no warning, and a fully ignored class is not listed as unmutated.
- **Limits.** The match is textual: a line of a raw string (`"""`) that ends in `// mutkt:ignore` counts as a comment. Block comments (`/* mutkt:ignore */`) and comments of other languages are not read. A file the sources do not hold (generated code) cannot carry comments.

### Exclusion file

For code that cannot take an annotation or a comment (generated or shared files), list the equivalent mutants in `mutkt-exclusions.txt`, in the project directory of the module that runs MutKt (next to its `build.gradle[.kts]`). Without the file nothing changes.

```text
# classGlob | methodGlob | operator | lines | reason
com.acme.gen.** | * | * | * | generated code
com.acme.Cache | key | arithmetic | 40-45 | the offset is zero by contract
com.acme.Cache | size | return-vals | 12 | callers only compare with zero
```

- **Format.** One row per line, five fields separated by ` | ` (a space, a pipe, a space): the class glob (the dotted name, as in [`excludedClasses`](dsl.md#class-globs)), the method name or glob (`*` and `?`, as a class glob), an [operator id](#reference) or `*`, the lines (`*`, a line `42` or a range `40-45`, the source lines the report shows) and the reason, which runs to the end of the line and may hold ` | `. Blank lines and lines starting with `#` are skipped.
- **Names.** Class globs are the `excludedClasses` ones: `com.x.Foo` does not match `Foo$Bar` or `Foo$add$1`, and `*` matches `$`, so `com.x.Foo*` covers them. Method names are the JVM's: `foo` does not match `foo$default`, a mangled `foo-abc123` or a lambda `add$lambda$0`, and a constructor is `<init>`; use `foo*`. A copy of an `inline` function belongs to the caller's class and method.
- **The reason is required.** It is what the [JSON report](json-schema.md) shows as `statusReason`, so a reader of the report can tell why a mutant was set aside.
- **Scope.** The mutants the row covers are left out exactly as with a [comment](#ignoring-a-line): not run, in no count or score, listed as `Ignored` in the JSON report; the summary and the Markdown report count them as `Ignored by exclusion file: N`. A mutant a comment already ignores counts once, as ignored by the comment. A [replay](dsl.md#replaying-mutants) by id still runs a mutant a row covers.
- **Errors.** A row with the wrong number of fields, an empty field (the reason too), lines that are not `*`, `42` or `40-45`, or an operator id MutKt does not know fails the run with a message that starts `mutkt-exclusions.txt:LINE`; ids are checked against every operator, enabled or not.
- **Stale rows.** A row whose class glob matches no class of the module warns with `exclusion at mutkt-exclusions.txt:LINE matches no class`, and one that matches a class but no site with `... matches no mutation site`, counted as for comments (before `excludedMethods`; code a noise filter or `@SuppressMutations` skips has no site). A row for a class that exists but the run does not target (excluded, or unchanged with `since`) or for an operator the run does not enable gives no warning.
- **Why a file.** An equivalent mutant in generated or shared code has no line to put a comment on, and a DSL list would hide the reasons and the line numbers in the build script; the file is reviewed in a diff like code. Gradle treats it as an input, so editing it reruns the task.

See also: [Parity with legacy 0.3.3](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/parity.md)
