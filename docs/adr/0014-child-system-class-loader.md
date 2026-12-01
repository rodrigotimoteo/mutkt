# 0014 Child JVM system class loader

## Context

A forked child's classpath (`-cp`, `java.class.path`) holds only MutKt's jars; the project's classes and dependencies live in a class loader created per run (`MutantClassLoader`, ADR 0008). A test that reads a project class or resource through the system class loader (`ClassLoader.getSystemResourceAsStream`, ASM's `ClassReader(String)`) got null there, while under the `test` task the project's classpath is the system classpath and the lookup works (MUTKT-232).

## Decision

The child starts with `-Djava.system.class.loader=…ChildSystemLoader`, a `URLClassLoader` over the JVM's built-in application loader. It holds one field, the current run's project loader: `JUnitTestExecutor` sets it when a run starts and clears it when the run ends. A child serves one run at a time (ADR 0008), so one field suffices.

- **Delegated:** resource lookups (`getResource`, `getResources`), to the project loader first and then the child's own classpath, as on the `test` task's system classpath. A mutated class reads as its mutated bytes.
- **Not delegated:** class loading. The JVM records the system loader as the initiating loader of any class it returns, so a later `Class.forName(name, …, systemLoader)` would get an earlier run's class. `getSystemClassLoader().loadClass(projectClass)` therefore still fails.
- **Hidden:** `META-INF/services/` files. The JDK loads providers through the system loader (`FileSystemProvider.installedProviders`), and a provider class that loader cannot load would throw.
- **Agents:** `appendToClassPathForInstrumentation` adds the jar of an agent attached at run time (MockK, Byte Buddy), which a custom system loader must provide.

The build's own `-Djava.system.class.loader` fails the task fast: it cannot be honoured together with MutKt's. A custom system loader makes JDK 21 log a CDS warning on every start, only noise, so the child turns CDS logging off (`-Xlog:disable -Xlog:all=warning,cds=off:stderr`, before the build's `-Xlog` arguments, which stay as they are). Frames travel on a loopback socket (ADR 0008), so JVM output on stdout is plain log output.

## Consequences

- The current project loader is JVM-wide mutable state, the second exception to the no-global-state rule after the probe registry (ADR 0010). It exists only in forked children; in-process the system loader is not MutKt's and nothing is set.
- A resource present both in MutKt's jars and in the project reads as the project's copy. MutKt's own code never reads resources through the system loader.
- A library that redefines the project's classes through the system loader does not work in a child. Byte Buddy's `ClassReloadingStrategy.fromInstalledAgent()` redefines only the classes in `Instrumentation.getInitiatedClasses(systemLoader)` and defines every other class it generates, redefined receivers included, as a new class in that loader. Under the `test` task the project's classes are defined by the system loader, so they are redefined in place. In a child the run's own loader defines them (ADR 0008), the system loader never initiates them, so Byte Buddy defines a second copy of the receiver in the system loader that the tests never call, and the copy fails with `NoClassDefFoundError` as soon as it names a project type (`ClassNotFoundException` from `URLClassLoader.findClass`, no `MutantClassLoader` frame). Delegating class loading to the project loader would only move the failure from the load to a redefinition that has no effect, and would make the system loader pin each run's classes. Making the system loader the defining loader of the project's classes would undo the per-run isolation. It stays a limit (MUTKT-271).
- Archived (CDS) application classes are disabled in the child, a small start-up cost.
- `java.sql.DriverManager` finds no project driver through this loader: it hides the service files and loads no project class, so drivers named in `jdbc.drivers` are not found. Service-file drivers do not depend on it. DriverManager reads the service files once per JVM, through the first run's context loader, so a reused child's later runs (when the classpath declares a driver) define `ProjectDrivers` in their project loader: it loads the run's drivers and deregisters them when the run ends; a driver that cannot load goes to the `--info` log, once per child. Robolectric children are fresh per run and never take this path. A timed-out run whose thread never ends keeps its drivers registered; the abandoned thread pins its loader anyway.
