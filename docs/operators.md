# Operators

Operators run when `operators` is empty (the default) are marked default-on; the others are opt-in until proven on real projects, and run only when their id is listed (`mutkt { operators.addAll(...) }`, see [dsl.md](dsl.md)). Listing ids selects exactly those: to run every operator, list all of them.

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
| `null-safety` | no | Flips null branches, drops `!!`, platform-type and `lateinit` null checks |
| `data-class-copy` | no | Replaces a data class `copy` call by null |
| `coroutine` | no | Replaces a coroutine builder or suspend call by its default value |
| `when-switch` | no | Sends an Int or String `when` case to the else branch, or the else to the first case |
| `remove-negation` | no | Removes a unary minus (`-x` to `x`) |
| `stdlib-swap` | no | Swaps a Kotlin stdlib call for its opposite (`first`/`last`, `any`/`none`, `take`/`drop`) |
| `extreme` | no | Replaces a whole method body with a default return (finds pseudo-tested methods) |
| `strings` | no | Empties a string literal or drops one part of a string template or concatenation (checks messages) |

Opt-in operators have sites in most Kotlin code and several yield mostly equivalent mutants (calls with no observable effect, parameter checks), so enabling them is a deliberate choice. Parity with the legacy engine is checked for every operator, default or not ([parity.md](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/parity.md)).

## Reference

| Id | Bytecode change | Kotlin before / after | Known equivalent mutants |
|---|---|---|---|
| `negate-conditionals` | `IFEQ`/`IFNE`, `IFLT`/`IFGE`, `IFGT`/`IFLE`, `IF_ICMPEQ`/`IF_ICMPNE`, `IF_ICMPLT`/`IF_ICMPGE`, `IF_ICMPGT`/`IF_ICMPLE`, `IF_ACMPEQ`/`IF_ACMPNE` swap to their negation | `if (a < b)` compiles to `IF_ICMPGE`, mutated to `IF_ICMPLT` (condition inverted) | Rare; a condition guarding two identical branches. `IFNULL`/`IFNONNULL` are never emitted: null checks belong to `null-safety`, which is Kotlin-only, so no operator mutates them in a Java class (intended). |
| `arithmetic` | I/L/F/D `ADD`<->`SUB`, `MUL`<->`DIV`, `REM`->`MUL`. Unary `NEG`, `IINC` and string concatenation are not sites. | `a + b` / `a - b`; `a * b` / `a / b`; `a % b` / `a * b` | `x + 0`, `x - 0`, `x * 1`, `x / 1`; `x * 0` vs `x / 0` is not equivalent for int (throws). |
| `conditionals-boundary` | `IFGE`<->`IFGT`, `IFLE`<->`IFLT`, `IF_ICMPGE`<->`IF_ICMPGT`, `IF_ICMPLE`<->`IF_ICMPLT`. Long and double compare via `LCMP`/`DCMPx` then `IFxx`, so they are covered by the `IF*` rows. `IF_ACMP*` is not mutated. | `a < b` / `a <= b`; `x >= 0` / `x > 0` | Loop or range bounds where the equal case is unreachable (`i < n` with `i != n` guaranteed); `> Int.MAX_VALUE`-style guards |
| `null-returns` | `ARETURN` becomes `POP`, `ACONST_NULL`, `ARETURN` for methods returning an object type, except arrays and `java.util` `List`, `Set`, `Map`, `Collection` (left to `empty-returns`). A method of a Kotlin class (one carrying `kotlin.Metadata`) that kotlinc declares non-null (`@org.jetbrains.annotations.NotNull` on the method) is not a site: null is impossible there in Kotlin and callers fail with an NPE at once. Nullable returns and those of unknown nullability are sites: kotlinc annotates no private member, generic `T` or inferred platform type, and in a Java class the annotation is not trusted. An `ARETURN` of a value [already returned](#values-already-returned) as null or as `GETSTATIC kotlin/Unit.INSTANCE` is not a site (the trailing `Unit` of a suspend lambda or any method typed `Object`: callers never read a `Unit` result). | `fun find(): User? = cache[id]` / `return null` | Methods whose result callers never use; a return already null on every path that reaches it through a merge label |
| `return-vals` | `IRETURN`/`LRETURN`/`FRETURN`/`DRETURN` become `POP`/`POP2`, zero constant, same return. Boolean (`Z`) returns, reference returns, `void` and returns of a value [already returned](#values-already-returned) as zero (`ICONST_0`/`LCONST_0`/`FCONST_0`/`DCONST_0`, `BIPUSH`/`SIPUSH 0`, `LDC` of `0`, `0L`, `0f` or `0.0`) are not sites; `-0.0` is a value of its own and stays a site. | `return x` / `return 0` (`0L`, `0f`, `0.0`) | Primitive fields/values that are already zero |
| `empty-returns` | `ARETURN` becomes `POP`, an empty value, `ARETURN` for methods returning an array (`new T[0]`, component type kept) or `java.util` `List`, `Set`, `Map`, `Collection` (`Collections.emptyList()`/`emptySet()`/`emptyMap()`; `Collection` gets an empty list), and for a `String` method of a Kotlin class that kotlinc declares non-null (`LDC ""`; a nullable or unknown `String` is `null-returns`' site). A method whose name has a `-` (mangled for a value class, such as `constructor-impl`) gets no `""`, since the `String` may be a value class's underlying value and `""` would bypass its `init` checks. In a non-null `String` method an `ARETURN` of a null (the unreachable return after a `lateinit` getter's throw) is not a site. Delegates kotlinc emits (a multifile facade, a `@JvmStatic` companion function, `DefaultImpls`) get their own `""` mutant, as they already got null ones. The empty value is the shared `java.util.Collections` singleton, a fresh zero-length array or `""`. A return of a value [already returned](#values-already-returned) as an empty-collection factory call, a zero-length array creation or `LDC ""` is not a site. | `return items` / `return emptyList()`; `return name` / `return ""` | Methods whose result callers never use; a return already empty on every path that reaches it through a merge label |
| `true-returns` | In methods whose descriptor ends in `Z`, `IRETURN` becomes `POP`, `ICONST_1`, `IRETURN`, whatever computed the value (constant, local, comparison, call). An `IRETURN` of a value [already returned](#values-already-returned) as `ICONST_1` is not a site. | `return a > 0` / `return true` | Methods that already return true on every path through a merge label; unused results. Shares each `IRETURN` with `false-returns` but the mutants differ. |
| `false-returns` | Same as `true-returns` with `ICONST_0`. | `return a > 0` / `return false` | As `true-returns` with false |
| `constructor-calls` | The whole `NEW`, `DUP`, args, `INVOKESPECIAL <init>` sequence is replaced by the args popped (`POP`/`POP2` per descriptor) and `ACONST_NULL`. Nested constructions are separate sites (inner first). `super()`/`this()` calls, `StringBuilder` constructions (string templates), constructions directly followed by `ATHROW` (`throw X()`) or `ARETURN` (a returned construction is `null-returns` territory) and any other shape are not sites. | `Box(a)` / `null` (callers fail with an NPE, or null reaches a null-checked parameter) | Objects whose constructor has no effect and whose value is never used |
| `increments` | `IINC` with a non-zero increment has its sign flipped (`i++` to `i--`, `i += 5` to `i -= 5`). Wide `IINC` (increments beyond a byte) is flipped too, except -32768, which has no positive counterpart. Kotlin emits `IINC` only for small int constants (`i += 1000` is `IADD`, a site of `arithmetic`); long, float and double increments are also `ADD`. | `i++` / `i--`; loop counters of `for`, `while` and `do` | A counter whose value is never read; loops that then never end are reported as TIMEOUT, not equivalent |
| `void-method-calls` | An `INVOKEVIRTUAL`/`INVOKEINTERFACE`/`INVOKESTATIC` returning `void` is replaced by pops for its arguments (`POP2` for long/double) and receiver, or a `NOP` when nothing is on the stack. Void `JobKt` statics (`ensureActive`) belong to `coroutine`. `INVOKESPECIAL` is a site only for a private method of the class itself (the call's owner is the class being mutated; no debug info needed); constructors and super calls, `invokedynamic` and compiler plumbing (`kotlin/jvm/internal/*` such as `Intrinsics`, `kotlin/coroutines/intrinsics/*`, `kotlin/coroutines/jvm/internal/*`, `ResultKt`) are not sites. | `log(x)` / (call removed) | Calls without observable effect (logging, caches, idempotent setters). String templates compile to `StringBuilder.append`/`toString` calls and `Intrinsics.areEqual` backs `==`: all become noisy, mostly equivalent mutants, so `kotlin/jvm/internal/*` (including `Intrinsics`) is skipped but `StringBuilder` calls are not. |
| `non-void-method-calls` | An invoke returning a value is replaced by the same pops and the return type's default: `ICONST_0` (int, boolean, byte, char, short), `LCONST_0`, `FCONST_0`, `DCONST_0`, `ACONST_NULL` (objects and arrays). A call whose callee is declared non-null by kotlinc in a Kotlin class is not a site; the callee is looked up in the owner and its supertypes on the project and test runtime classpath, and a `foo$default` bridge counts as `foo`. An unknown callee (not on the classpath, private, generic, Java or JDK, or annotated in a Java class) stays a site. `kotlin/Unit` returns and suspend calls (last parameter `Continuation`) are not sites; exclusions as for `void-method-calls`; data class `copy` calls belong to `data-class-copy`; coroutine builder and suspend calls belong to `coroutine`. | `val n = repo.count()` / `val n = 0`; `repo.find(id)` / `null` for a nullable or Java result | Results already zero/null; results that are discarded or only used by logging. Overlaps by effect, not by bytes, with `null-returns`/`return-vals` for `return f()`. |
| `sealed-when` | Makes one `when` branch unreachable. A type test becomes false (`INSTANCEOF` is replaced by `POP`, `ICONST_0`; the object-branch `Intrinsics.areEqual(subject, X.INSTANCE)` by `POP2`, `ICONST_0`) when the same local is tested at least twice in the method, so a branch is skipped for the next one or the else path. An enum `when` (`TABLESWITCH`/`LOOKUPSWITCH` on `ordinal()`: with the `$WhenMappings` array, or directly when the `ordinal()` owner is an enum class the generator can read from the analysed classes, the classpath or the JDK; an owner it cannot read is not assumed to be an enum, so a direct `when (e.ordinal)` over it has no site, and a plain class with its own `ordinal()` method is never one) gets one site per body: its cases are redirected to the switch default (cases already going to the default, such as the unmapped ordinal 0 of a nullable `when`, are not sites). A lone type test, tests on different locals, a one-entry enum `when` (a plain comparison, left to `negate-conditionals`) and Int or String switches are not sites. | `is Circle -> a` / branch never taken: falls to the next branch, the else, or `NoWhenBranchMatchedException`; `Color.RED -> 1` / `RED` goes to the default | A branch no test reaches; a branch whose body equals the else body; the last branch of an exhaustive when whose type the subject can never have. The rule fires on any two type tests of one local, sealed hierarchy or not (the operator sees no class hierarchy), and a reused local slot can credit tests of two unrelated variables to one chain. Site descriptions name the switch key (a `$WhenMappings` index), not an enum entry or ordinal. |
| `null-safety` | `IFNULL`<->`IFNONNULL` swap. A call to `kotlin/jvm/internal/Intrinsics.checkNotNull`, `checkNotNullExpressionValue` or `throwUninitializedPropertyAccessException` is replaced by pops for its arguments (the compiler follows the lateinit throw with `ACONST_NULL`, so the getter then returns null). `checkNotNullParameter` (the check kotlinc inserts for each non-null parameter), `throwNpe` and `throwJavaNpe` are not sites. Only classes carrying `@kotlin.Metadata` have sites (a Java null check is the author's own: no operator, this one or `negate-conditionals`, mutates a Java `IFNULL`/`IFNONNULL`, by design); methods the framework skips (constructors) get no site. | `s?.length`, `s ?: d`, `s == null` flip their branch; `s!!`, a platform-type result check or a `lateinit` read stops failing fast | Parameter checks are not mutated: Kotlin callers cannot pass null, so removing one is equivalent unless Java or reflection calls in (0 kills of 524 such survivors on the e2e corpus). Still equivalent: a platform check whose value is never dereferenced; a flipped branch where both arms agree. Legacy 0.3.3 removed parameter checks. |
| `data-class-copy` | A call recognised as a data class copy is replaced by pops for its arguments (`POP2` for long/double) and receiver, then `ACONST_NULL`. Two shapes: `INVOKEVIRTUAL owner.copy(...)` with at least one argument returning `owner`, and `INVOKESTATIC owner.copy$default(owner, ..., int, Object)` returning `owner` (the default-argument bridge). The data class is the callee's, in a class the operator never sees (only the class under mutation is known), so the rule is structural: a plain class with a same-shaped `copy` method is a site too. Independent of the order of methods and classes. Lookalikes that are not data classes (`Bitmap.copy`, a user `copy` returning its own type) are claimed by this operator, not by `non-void-method-calls`. A value class property mangles the name to `copy-<hash>`: such calls are not matched and stay `non-void-method-calls` sites. | `p.copy(x = 1)` / `null` (callers fail with an NPE) | Copies whose result is unused. For `return x.copy(...)` the effect overlaps with `null-returns`/`return-vals` (different instructions, same visible outcome). Calls of this shape are not sites of `non-void-method-calls` (it would emit the same mutant). |
| `coroutine` | A static call on `kotlinx/coroutines/BuildersKt` (`launch`, `async`, `runBlocking`, `withContext`) or `JobKt` (`Job()`, `ensureActive`), or a call of a suspend function (`INVOKESTATIC`/`INVOKEVIRTUAL`/`INVOKEINTERFACE`, or `INVOKESPECIAL` of a private method of the class itself, whose descriptor ends `Lkotlin/coroutines/Continuation;)Ljava/lang/Object;`, or `Continuation;` followed by one `I` per default mask (one per 32 parameters) and `Ljava/lang/Object;)Ljava/lang/Object;` for the `foo$default` bridge of a suspend call with default arguments), is replaced by pops for its arguments and receiver and the return type's default (null for objects, nothing for `void`). The suspension marker `IntrinsicsKt.getCOROUTINE_SUSPENDED()`, the `kotlin/coroutines/intrinsics/*` and `jvm/internal/*` helpers, `ResultKt.throwOnFailure` and `Boxing` are never sites, so label switches and suspension checks stay as the compiler wrote them: the replaced call simply completes at once with null. The call that resumes a suspend function from its continuation class (an `invokeSuspend(Object)` of a class whose superclass is `kotlin/coroutines/jvm/internal/ContinuationImpl`; suspend lambdas extend `SuspendLambda` and keep their sites) is not a site. `GlobalScope` has no statics: `GlobalScope.launch` is a `BuildersKt` call. Independent of the order of methods. | `val j = launch { work() }` / `val j = null` (`j.join()` fails with an NPE); `launch { work() }` as a statement / the launch is dropped; `val n = fetch()` / `null` (callers unboxing it fail with an NPE) | `delay(...)` (a skipped delay changes timing only); calls whose result is unused and whose effect is covered by `launch` fire-and-forget tests that do not wait. Needs kotlinx.coroutines on the mutated code's classpath to produce builder sites; suspend calls need only the stdlib. Calls of this shape are not sites of `void-method-calls` or `non-void-method-calls` (they would emit the same mutant). |
| `when-switch` | A `TABLESWITCH`/`LOOKUPSWITCH` (a `when` over Int, Char or String constants) gets one site per body that redirects its cases to the switch default (cases already going there are not sites; cases sharing a body move together), and one site that redirects the default to the case with the lowest key that does not already go there. A String `when` with at least three branches switches on `hashCode()`, and under each hash case checks `s.equals("constant")` for every constant with that hash, each check jumping to its body. There each constant is its own site, also when constants share a hash or a body: its check jumps to the default instead. The default goes to the body of the first constant checked under the lowest hash (sending it to the check would fail and come back, an equivalent mutant by construction), and descriptions name the constants. A hash case whose checks skip on a mismatch (javac's two-stage switch, whose first switch only sets an index for a second one) is redirected as a whole and gives no default site; the second switch is an Int switch with its own sites. A switch on an `ordinal()` call (an enum `when`, through `$WhenMappings` or directly, and any user `ordinal()` method) is left to `sealed-when`, whatever classes the generator can read. The `label` switch of a coroutine state machine (in a suspend function or `invokeSuspend`) is not a site. A `when` in a finally block is one site per branch that changes every copy. Two-branch String `when`s and `when`s with non-constant conditions compile to comparisons (`negate-conditionals`). | `2 -> 28` / `2` takes the else branch; `else -> 0` / unmatched values take the first case's body | A case whose body equals the else body; a default no value reaches. For a String `when` the default site sends unmatched hashes to the first body, but a String whose hash matches a case and that fails its checks still reaches the else. A `when (c.ordinal)` on a plain class's own `ordinal()` method has no site from any operator. |
| `remove-negation` | `INEG`/`LNEG`/`FNEG`/`DNEG` is removed (it pops and pushes one value of the same width, so the stack is unchanged). The second of two adjacent identical negations (`-(-x)`) is not a site, since removing either gives the same mutant. Negative literals (`-5` is a constant), subtraction, `inv()` and an `operator fun unaryMinus` call are not sites. | `-a` / `a` (also for `Byte`/`Short`, widened to `Int` first) | `x` is zero; `Int.MIN_VALUE`/`Long.MIN_VALUE` (their negation is themselves); a value only used through `abs`, a square or `x == 0`; float `-0.0` vs `0.0` is told apart only by division, `toString` or boxed `equals` |
| `stdlib-swap` | An `INVOKESTATIC` on `kotlin/collections/CollectionsKt`, `kotlin/collections/ArraysKt`, `kotlin/sequences/SequencesKt` or `kotlin/text/StringsKt` is renamed to its partner, keeping owner and descriptor: `any`/`none`, `first`/`last`, `firstOrNull`/`lastOrNull`, `minOrThrow`/`maxOrThrow` (what `min()`/`max()` compile to), `minOrNull`/`maxOrNull`, `minWithOrThrow`/`maxWithOrThrow`, `minWithOrNull`/`maxWithOrNull`, `take`/`drop`, `sorted`/`sortedDescending`, both ways, plus the hidden pre-1.7 `min`/`max`/`minWith`/`maxWith` that old binaries call. In each of these owners every overload of one name has a twin with the same descriptor under the other (a test checks this against the stdlib the build runs on, and each pair was added in the same Kotlin release, so a missing twin, which would fail with a `NoSuchMethodError` counted as a kill, is not expected), so the stack is unchanged. A call taking a function type is a site only as `filter`/`filterNot` (on `Sequence` they are lazy, not inline). Out of scope because they never compile to a call: overloads taking a lambda (`any {}`/`all {}`/`none {}`, `first {}`/`last {}`, `minBy`/`maxBy` and their `OrNull` forms, `filter`/`filterNot` on collections, arrays and strings, `sortedBy`/`sortedByDescending`) are inline, so `any`/`all` has no site at all (`all` exists only with a predicate); `isEmpty`/`isNotEmpty` are `@InlineOnly` on collections, arrays and strings (a `Collection.isEmpty()` interface call is followed by a branch that `negate-conditionals` inverts). `Map` calls (`MapsKt`) are not sites. | `xs.first()` / `xs.last()`; `xs.take(2)` / `xs.drop(2)`; `xs.min()` / `xs.max()`; `seq.filter { p }` / `seq.filterNot { p }` | Collections with one element or all elements equal (`first`/`last`, `min`/`max`, `sorted`/`sortedDescending`); an empty collection for `take`/`drop` and `filter`/`filterNot` (both give an empty result) and `first`/`last` (both throw); `any`/`none` always return opposite values, so they are equivalent only when the result is unused; a result only used through its size when `take(n)` and `drop(n)` sizes happen to match (`n` is half the size). Shares each call instruction with `non-void-method-calls`, but the mutants differ (a renamed call vs a default value). |
| `extreme` | One site per mutable method, at its first line number (or first instruction without debug info). The whole body, its try-catch blocks and local variable table are replaced by a return of a default value: `RETURN` for `void`; `ICONST_0`/`LCONST_0`/`FCONST_0`/`DCONST_0` for primitives (false for `Z`); `LDC ""` for `String`; an empty value as in `empty-returns` for arrays and `java.util` `List`, `Set`, `Map`, `Collection`; `ALOAD 0` (`this`) for an instance method returning its own class (a builder); `ACONST_NULL` for any other reference type, suspend functions included. A body that is already exactly that return (`{}`, `= 0`, `= false`, `= ""`, `= null`, `= this`, `= emptyList()` and the other Kotlin or `Collections` empty factories, a zero-length array) is not a site. Bodies that only look trivial in source still are: `= Unit` compiles to a `GETSTATIC kotlin/Unit.INSTANCE` for a `Unit` return type, and a body that starts with a `checkNotNullParameter` call differs from the bare return, so both get a mutant. The `invokeSuspend` of the continuation class kotlinc generates for a suspend function (a `ContinuationImpl` or `RestrictedContinuationImpl` subclass) is not a site, since it only resumes the function; suspend lambdas and Kotlin 2 lambda bodies (`foo$lambda$0`) are sites. A surviving mutant marks the method as pseudo-tested: tests run it, but no assertion depends on what it does. | `fun total(xs: List<Int>): Int { log(xs); return xs.sum() }` / `fun total(xs: List<Int>): Int = 0` | Methods whose effect no caller can observe (logging, caches, metrics); the overlap with `return-vals`, `null-returns`, `empty-returns` and `false-returns` on a getter or other single-expression body without side effects (same behavior, different bytes, so both mutants are kept) |
| `strings` | A non-empty `LDC` String becomes `LDC ""`. A `makeConcatWithConstants` call (`StringConcatFactory`, Kotlin templates and `+` on JVM 9+ targets) has one site per recipe part, in order: a run of text is cut from the recipe; a value has its `\u0001` tag and descriptor argument removed and is popped (`POP`/`POP2` for `long`/`double`), the values pushed after it going through fresh locals and back. A `StringBuilder.append(...)` returning the builder (the `-Xstring-concat=inline` form for JVM 1.8 targets, and `buildString {}`) is replaced by pops of its arguments, so the builder stays on the stack. A literal is not a site when it feeds a concatenation directly (dropping that part is the same mutant), or when it is a key. Keys are any argument of the `kotlin/jvm/internal` null checks, lateinit checks, reification markers and `Intrinsics.areEqual` (parameter names, `==`, so also a two-branch String `when`; `Intrinsics.stringPlus` takes text and keeps its site), the receiver of `String.equals`/`equalsIgnoreCase`, and the first `String` or `Object` argument of: `String.equals`/`equalsIgnoreCase` (a String `when` with three or more branches); `Class.forName`/`getMethod`/`getDeclaredMethod`/`getField`/`getDeclaredField`/`getResource`/`getResourceAsStream`; `ClassLoader.loadClass`/`getResource`/`getResources`/`getResourceAsStream`; `System.getProperty`/`setProperty`/`clearProperty`/`getenv`; `Integer.getInteger`, `Long.getLong`, `Boolean.getBoolean`; `Enum.valueOf` and a static `valueOf(String)` returning its own class outside `java/lang` (`enumValueOf`, `Color.valueOf`); a `java.util` map's (`Map`, `HashMap`, `TreeMap`, `ConcurrentHashMap`, ...) `get`/`put`/`containsKey`/`getOrDefault`; Android `SharedPreferences.get*`/`contains`, `SharedPreferences.Editor.put*`/`remove`, `Bundle`/`BaseBundle` `get*`/`put*`/`containsKey`/`remove` and `Intent` `*Extra`. Other arguments of these calls (a default, a stored value) stay sites. The literal is followed along straight-line code to the call that takes it; a literal stored in a local first, or reaching its call through a branch (an elvis default), is a site. Annotation values are not code; a `const val` is inlined where it is used and is a site there. A recipe with `\u0002` constants (text holding a tag character) has no site; the plain `makeConcat` bootstrap is not handled. | `"saved $id"` / `"$id"` or `"saved "`; `"done"` / `""` | Text no test reads (logs, unasserted messages); a dropped value that is `""` at run time. Each `StringBuilder.append` is also a `non-void-method-calls` site (a null builder there, a different mutant). |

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
Equivalent for calls without observable effect (logging, caches, idempotent setters).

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
val len = s?.length             // mutant: null branch flipped; s!! stops failing fast
```
The parameter checks kotlinc inserts are not sites: Kotlin callers cannot pass null.

### `data-class-copy`
```kotlin
val q = p.copy(x = 1)           // mutant: val q = null
```
Equivalent when the copy is unused.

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

## Noise filters

Site filters (`mutkt-asm/.../asm/filters`) recognise compiler-generated instructions only; user code is never filtered. They run inside site enumeration (`sitesOf`), so `discover` and `mutate` see the same list and an ordinal is an index into the filtered sites. Operators do not know about filters.

| Rule | Recognised by | Sites removed (corpus / parity) |
|---|---|---|
| `ComposeFilter` | In a method whose descriptor takes an `androidx.compose.runtime.Composer` (a `@Composable` function or lambda), the code the Compose compiler plugin inserts: every call on `Composer`, `Composer.Companion`, `ComposerKt`, `ScopeUpdateScope`, `RecomposeScopeImplKt` and `ComposableLambdaKt` (groups, `changed`, `getSkipping`, tracing, `updateScope`, `rememberComposableLambda`) and a String constant passed as the last argument of such a call (trace and source information, `strings` sites otherwise); a conditional jump on the result of such a call (also through the `DUP` of `endRestartGroup()`); a conditional jump whose operands are only the int parameters after the `Composer` (`$changed`, `$default`, ...), locals copied from them (`$dirty`), int constants and bit operations; and the jump on the `invalid` flag of the inlined `ComposerKt.cache` that `remember` becomes (the keys' `changed` results ORed into a local; it falls through to the `Composer.Empty` comparison), so only the calculation the user passed stays. Calls the user makes on `currentComposer` directly are filtered too: they have the same owner. Bit operations and int constants are no operator's sites, so they need no rule. The restart lambda the plugin generates for each restartable function (static, `(..., Composer, int)Unit`, calls `updateChangedFlags`) is noise as a whole. The user's branches, calls (including other composables), default values and lambdas stay. Tested on real Compose compiler output (Kotlin 2.1.10 plugin with strong skipping, Compose runtime 1.7.3): `remember` with no, one and two keys, default parameters, a stable class parameter, composable lambdas. No debug info needed. | not yet measured / 0 |
| `ContinuationFilter` | In a suspend function (last parameter `Continuation`, returns `Object`): the prologue `$completion instanceof Owner$fn$1` (on the continuation parameter's slot, followed by `IFEQ`), and the `label & MIN_VALUE` test and `label - MIN_VALUE` on the `label` field of exactly that continuation class. In the `invokeSuspend` of a named function's continuation (`label \|= MIN_VALUE` on its own `label`, then call the function again): every instruction except the call, which operators judge by the continuation's superclass (a filter only sees the class name). A user `label` field, even in a class nested in the owner, or an `instanceof` of a class outside the owner, is not matched. No debug info needed. | 106 / 6 |
| `InlinedBodyFilter` | Instructions whose innermost kotlinc marker is a `$i$f$name` local variable (an inline function body copied into a caller). The marker named after the method itself (the inline function's own body) and `$i$a$` lambda bodies, which the user wrote, stay. | 33 / 22 |
| `InlinedClassFilter` | In a regenerated `Caller$f$$inlined$g$1` class, everything outside `$i$a$` lambda bodies. Without debug info nothing is recognised. | 4 / 0 |
| `InlinedFinallyFilter` | kotlinc copies a finally body to the normal path, to every `return`/`break`/`continue` exit and to the catch-any handler. Per handler (a try-catch block without a type) the template is the handler's code after its `ASTORE e` up to `ALOAD e; ATHROW`. The copies start at the end of each try range that targets the handler, and before each `GOTO` to the end of the handler (the normal path has no range of its own when the try body ends just before it). A copy matches when it has the same opcodes and operands, locals the body declares renamed one-to-one (slots it reads before writing must be the same), and jumps landing at the same offset inside it (or at the end of the finally body). Every instruction of the copies after the first (in instruction order) is noise; the first copy keeps the site, its ordinal and its line. `mutate` applies the operator to the first copy and to the same-description sites of the other copies, so a finally site is one mutant that changes every path. No debug info needed. If any copy after a try range differs, or copies overlap another group, or the bytecode has an unexpected shape, nothing is grouped for that handler and the copies stay separate mutants. A finally that returns or throws on its own has no `ALOAD e; ATHROW` end and is not grouped. `use {}` is grouped too: its `closeFinally` is one site. A twin the operator does not report with the same description (an operator that looks beyond the copy) keeps its original code. | see `InlinedFinallyFilterTest` |
| `StringWhenFilter` | `s.hashCode()` before a switch whose every case leads to `s.equals("constant")`, and those `equals` calls (a `when` on a String with at least three branches). Each `equals` must have the local the hash was taken from as receiver, a String constant as argument, and an `IFNE` that is followed by the next guard or by the `GOTO` to the switch default. A user `when (s.hashCode())` is not matched, nor are cases that compare another receiver, return the result or branch on it differently. The branch jumps stay. A hand-written `switch (s.hashCode())` that spells the same guard chain would still be dropped (not seen in compiler output of ordinary code). | 8 / 0 |
| `ResumeMessageFilter` | In a suspend function or `invokeSuspend`: the `LDC "call to 'resume' before 'invoke' with coroutine"` of the `IllegalStateException` kotlinc throws when the state machine's label matches no suspension point (otherwise a `strings` site, and an equivalent mutant: the user can neither write nor reach that branch). No debug info needed. | not yet measured |
| `SuspendMarkerFilter` | In a suspend function or `invokeSuspend`: an `IF_ACMPNE` whose right operand is `COROUTINE_SUSPENDED` (the local kotlinc stores the marker in, or a direct `getCOROUTINE_SUSPENDED()` call after a tail call; on the corpus the marker is always the right operand of an `IF_ACMPNE`), the `ARETURN` it falls through to, any `ARETURN` of that local, and `return Unit.INSTANCE` in a suspend function whose generic signature declares `Continuation<? super Unit>`. Mutating a marker check made the state machine resume a finished continuation or spin (48 of the 77 gate timeouts). A user `===` stays, and so does a `return Unit` in a suspend function declared `Any` or generic, or in a suspend lambda (its declared type is in the class signature, which a filter does not see). No debug info needed. | 238 / 7 |
| `WhenMappingsFilter` | Only the `ordinal()` call after `GETSTATIC X$WhenMappings.$EnumSwitchMapping$n; SWAP` (an enum `when`). The switch, the table lookup and the branches stay, so `sealed-when` sites on enum switches are not hidden (the sealed-when tests pass). The user's own `table[e.ordinal]` has no `SWAP`. | 4 / 1 |

Inlined code is located through the class's SMAP (the Kotlin stratum of its `SourceDebugExtension`), also inside `sitesOf`. kotlinc numbers lines it inlines from another file after the class's own lines and maps each range back to its file and line; a mutant is reported at that file and line. A site on a line mapped to another outermost class (a library, or another class of the project) is a copy and dropped. This matters for the classes kotlinc regenerates for a `Flow` `map`/`filter`/`combine` (`Caller$f$$inlined$map$1$2`): their `SourceFile` is the library's (`Emitters.kt`) and their code is the library's `collect`/`emit` plumbing around the user's lambda, which is reported at its line in the caller's file. A site in such a class whose line maps nowhere has neither file nor line, rather than a line of the library's file. A class without an SMAP keeps its `SourceFile` and lines. All JSR-045 line forms are read (`in:out`, `in#file,count:out,increment`, a file id carried over from the previous line); a file entry without a path counts as the class's own when it has the class's `SourceFile` name, and an SMAP line that cannot be read fails the run with a message naming the class.

Not filters, because nothing needs one: `$default` bridges and the `$WhenMappings` class (synthetic or only `<clinit>`, skipped by the skip rules: 0 sites before and after), and `Intrinsics.areEqual` and the lateinit `throwUninitializedPropertyAccessException` (`kotlin/jvm/internal/*` calls are not sites of the call operators; the null checks around them belong to `null-safety`).
A user-defined inline function is not mutated at all: `isMutable` skips a method whose own `$i$f$<its name>` marker runs to the end of the body (`isInlineFunctionOriginal`, shared with `InlinedBodyFilter`; the marker of a copy ends before the caller's return, so a regular method named like the inline function it calls stays mutable and its copy is filtered; mangled names of internal and value-class functions appear in the marker unchanged), so neither the original body nor its copies in callers are sites, and the original would otherwise leave survivors that only a Java or reflection call could kill. Callers' own code stays mutated. Blind spot: Java callers and function references of inline functions are not mutation-tested; a `::inlineFn` reference compiles to a regenerated class whose `invoke` holds a copy of the body (no call of the original). The marker is a local variable, so a class compiled without debug info still has its inline functions mutated.
Members kotlinc generates for a data class or data object (`equals(Object)`, `hashCode()`, `toString()`, `componentN()`, `copy(...)`, and the `componentN-<hash>` and `copy-<hash>` forms kotlinc gives them when a value class is in the signature; `copy$default` is synthetic anyway) are not mutated either: `mutableMethods` skips them for `discover` and `mutate` alike, because tests cannot meaningfully kill their mutants. kotlinc (K2, and K1 with the JVM IR backend) writes no line number into these members, while a member the user declares, such as a `toString` override in a data class or an `equals` of a regular class, has its own lines and stays mutated. The rule applies only to classes carrying `@kotlin.Metadata` with line numbers in some method: without debug info every method lacks lines, so nothing is recognised. A value class's generated members have the same shape and are skipped too: the `equals(Object)`, `hashCode()` and `toString()` wrappers, the `equals-impl`, `equals-impl0`, `hashCode-impl` and `toString-impl` statics that hold their code, and `box-impl`/`unbox-impl` (most value-class survivors in a field run on an Android app were these). `constructor-impl` stays mutated, as it holds the `init` blocks, and so does a `toString` the user writes on a value class (its `toString-impl` has lines). Legacy 0.3.3 mutated the data class members (deviations D16a to D16f).
Forwarders kotlinc generates for an interface implemented by a delegate (`class Q : StateFlow<T> by state`, `class A : List<X> by list`, also in an `object : I by d`) are skipped by `mutableMethods` too: they have no line number, so their mutants were reported at line 1 of the file, and they only call the delegate. A forwarder is recognised by its shape (`isDelegationForwarder`), not by its name: no line number, then the `checkNotNullParameter` calls of its parameters, `ALOAD 0`, a `GETFIELD` of this class (the `$$delegate_N` field, or the property field when the delegate is a `private val` constructor property), every parameter loaded in order (boxed or cast for a generic interface), one `INVOKEINTERFACE`, an optional cast or unboxing, and a return. The callee name is not compared, because kotlinc maps some Kotlin names to Java ones (`getSize` calls `List.size`, `removeAt` calls `List.remove`). Suspend members are forwarded the same way (the continuation is the last parameter). An override the user writes in such a class has its own lines and stays mutated, even when it only calls the delegate. Like data members, forwarders are recognised only in a Kotlin class with line numbers in some method. The other line-less members kotlinc adds to a class implementing a read-only Kotlin collection (the `add`/`remove`/`clear` stubs that throw `UnsupportedOperationException` and the `toArray` bridges to `CollectionToArray`) are not forwarders and keep their sites. Known gap: a value class implementing an interface `by` its property (`@JvmInline value class Ids(val ids: List<Int>) : List<Int> by ids`) forwards through static `-impl` methods that take the unboxed value instead of reading a field; they do not match the shape and stay mutated.
The `values()`, `valueOf(String)` and `getEntries()` of a Kotlin enum class are skipped the same way, by exact name and descriptor rather than missing lines: some kotlinc versions give them a line number, and kotlinc rejects a user declaration with these signatures (D18a to D18c). A SAM adapter, the synthetic `Caller$sam$Iface$0` class implementing `kotlin.jvm.internal.FunctionAdapter` that wraps a function value converted to a SAM interface, has no mutable methods: its `equals`, `hashCode`, `getFunctionDelegate` and forwarding call are all generated. Callable-reference classes (`X::y`), also synthetic, stay mutated: the user wrote the reference, and tests kill most of their mutants.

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
| Value class `equals-impl`, `hashCode-impl`, `constructor-impl` | 4 (3 / 1 / 0 / 0) | kept at the time; the `-impl` statics other than `constructor-impl` are skipped since (skip rule, which also covers `box-impl`/`unbox-impl`), after a field run where they were most value-class survivors | 0 at the time |
| Callable-reference classes | 36 (19 / 0 / 17 / 0) | kept (user-written reference) | 0 |
| `$default` bridges, data class members, `access$` accessors, `$$delegatedProperties`, lateinit checks, `NoWhenBranchMatchedException` throws | 0 | already skipped (synthetic, `<clinit>`, data member rule) or no site of a default operator | 0 |
| Compose compiler plugin code in `@Composable` methods (`$changed` masks, `isTraceInProgress`, `getSkipping`, `remember`) | 824 (0 / 0 / 824 / 0) | `ComposeFilter` (added after this measurement) | architecture-samples `:app`: 981 → 180 mutants, score 8.4% → 45.6% (2026-11-28) |
| KSP/kapt-generated sources (Room `_Impl`, Moshi `JsonAdapter`) | 238 (42 / 75 / 121 / 0) | kept: generated source, not bytecode; exclude with a class filter | 0 |

Removed 437 of 4891 mutants: Killed 1322 to 1268, Survived 331 to 321, NoCoverage 3161 to 2837, Timeout 77 to 28.

## Suppression

`@SuppressMutations(operators = [...], reason = "...")` on a class or function skips mutants: no `operators` means all, otherwise only the listed ids. Names are checked against every operator, enabled or not, so a suppression for a disabled operator is valid; an unknown name fails the run and lists all valid ids.
Class and function suppression are unioned. Nested, inner, companion and anonymous classes inherit from the enclosing class, and anonymous classes also from the enclosing function. Class filters never change this: suppressions are read from every class on the input, so targeting only `Outer$Inner` still honors `Outer`'s annotation.
A function's lambda bodies (`f$lambda$N`) are suppressed with it; they match by name, so every overload named `f` covers them. A function's own annotation matches name and descriptor.
Limits: inline function bodies are never mutated (see Noise filters), so suppressing one has no effect. Property accessors are suppressed only through their class.

See also: [Parity with legacy 0.3.3](https://github.com/rodrigotimoteo/mutkt/blob/master/docs/parity.md)
