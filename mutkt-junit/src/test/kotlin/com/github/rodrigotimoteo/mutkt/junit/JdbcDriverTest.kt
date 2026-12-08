package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.testing.compileJava
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

// DriverManager reads the java.sql.Driver service files once per JVM, but each run defines the drivers again in its
// own loader, and DriverManager only hands a caller the drivers its loader can see.
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class JdbcDriverTest {
    @TempDir
    lateinit var dir: Path

    private val closeables = mutableListOf<AutoCloseable>()

    @AfterEach
    fun close() {
        closeables.forEach(AutoCloseable::close)
        System.clearProperty(DEREGISTERED)
        System.clearProperty(JAVA_DRIVER_STATE)
    }

    private class Layout(
        val tests: List<ClassFile>,
        val testDir: Path,
        val driverDir: Path,
    )

    // The driver and its service file stand in for a JDBC driver jar among the test dependencies.
    private fun layout(): Layout {
        val classes = compileKotlin(SOURCE, inheritClassPath = true).map { ClassFile(it.key, it.value) }
        val (driver, tests) = classes.partition { it.name.startsWith("p.FakeDriver") }
        val driverDir = writeDriver(dir.resolve("driver"), driver, "p.FakeDriver")
        return Layout(tests, writeClasses(dir.resolve("test"), tests), driverDir)
    }

    private fun writeDriver(
        target: Path,
        classes: List<ClassFile>,
        driver: String,
    ): Path {
        writeClasses(target, classes)
        Files.createDirectories(target.resolve("META-INF/services"))
        Files.writeString(target.resolve("META-INF/services/java.sql.Driver"), "$driver\n")
        return target
    }

    // The first run leaves the lookup to DriverManager, which this test JVM may have done already: it is not asserted.
    @Test
    fun `every later run finds the project's drivers and deregisters them when it ends`() {
        val layout = layout()
        val classpath = listOf(layout.testDir, layout.driverDir) + runtimeJars()
        val executor = JUnitTestExecutor(emptyList(), layout.tests, classpath).also(closeables::add)
        executor.baseline(deadline)
        assertEquals(Outcome.Survived, executor.baseline(deadline).outcome)
        assertEquals(Outcome.Survived, executor.baseline(deadline).outcome)
        assertEquals("2", System.getProperty(DEREGISTERED))
    }

    @Test
    fun `every run of a reused child finds the project's drivers`() {
        val layout = layout()
        val settings =
            ForkSettings(
                Path.of(System.getProperty("java.home"), "bin", "java"),
                emptyList(),
                emptyMap(),
                null,
                dir.resolve("main").also(Files::createDirectories),
                layout.testDir,
                listOf(layout.driverDir) + runtimeJars(),
                1,
                derivedEngineClasspath(),
            )
        val executor = ForkedTestExecutor(settings).also(closeables::add)
        // The project has no Calc: replacing it leaves the tests as they are.
        repeat(3) { assertEquals(Outcome.Survived, executor.run(mutantOf(), mutantBytes(CALC), deadline)) }
        assertEquals(1, executor.startedChildren)
    }

    private fun javaDriver(): Path {
        val classes = compileJava(JAVA_DRIVER, "JavaDriver.java").map { ClassFile(it.key, it.value) }
        return writeDriver(dir.resolve("java"), classes, "j.JavaDriver")
    }

    // Opens the drivers of the second run on [classpath], after a first run that leaves them to DriverManager.
    private fun secondRun(
        classpath: List<Path>,
        failed: (String) -> Unit = {},
        use: () -> Unit = {},
    ) {
        val drivers = JdbcDrivers(classpath, emptySet())
        assertEquals(emptyMap<String, ByteArray>(), drivers.forRun())
        projectLoader(classpath, javaClass.classLoader, drivers.forRun(), emptyMap()).use { loader ->
            drivers.open(loader, failed).use { use() }
        }
    }

    // The project's classpath may lack the Kotlin stdlib.
    @Test
    fun `a later run's drivers load and deregister without the Kotlin stdlib`() {
        secondRun(listOf(javaDriver())) { assertEquals("registered", System.getProperty(JAVA_DRIVER_STATE)) }
        assertEquals("deregistered", System.getProperty(JAVA_DRIVER_STATE))
    }

    @Test
    fun `a driver that cannot load is reported once per executor`() {
        val missing = writeDriver(dir.resolve("missing"), emptyList(), "j.Missing")
        val drivers = JdbcDrivers(listOf(missing), emptySet())
        val failures = mutableListOf<String>()
        drivers.forRun()
        repeat(2) {
            projectLoader(listOf(missing), javaClass.classLoader, drivers.forRun(), emptyMap()).use { loader ->
                drivers.open(loader, failures::add).close()
            }
        }
        assertEquals(1, failures.size, failures.toString())
        assertTrue("j.Missing" in failures.single(), failures.single())
    }

    @Test
    fun `no run defines the drivers class without a driver service file or when the project has that class`() {
        val noService = JdbcDrivers(listOf(dir), emptySet())
        val own = JdbcDrivers(listOf(javaDriver()), setOf(ProjectDrivers::class.java.name))
        repeat(2) {
            assertEquals(emptyMap<String, ByteArray>(), noService.forRun())
            assertEquals(emptyMap<String, ByteArray>(), own.forRun())
        }
    }

    private companion object {
        const val DEREGISTERED = "mutkt.test.fakeDriverDeregistered"
        const val JAVA_DRIVER_STATE = "mutkt.test.javaDriverState"

        val JAVA_DRIVER =
            """
            package j;

            import java.sql.*;

            public class JavaDriver implements Driver {
                static {
                    try {
                        DriverManager.registerDriver(
                            new JavaDriver(), () -> System.setProperty("$JAVA_DRIVER_STATE", "deregistered"));
                        System.setProperty("$JAVA_DRIVER_STATE", "registered");
                    } catch (SQLException e) {
                        throw new ExceptionInInitializerError(e);
                    }
                }

                public Connection connect(String url, java.util.Properties info) { return null; }
                public boolean acceptsURL(String url) { return false; }
                public DriverPropertyInfo[] getPropertyInfo(String url, java.util.Properties info) {
                    return new DriverPropertyInfo[0];
                }
                public int getMajorVersion() { return 1; }
                public int getMinorVersion() { return 0; }
                public boolean jdbcCompliant() { return false; }
                public java.util.logging.Logger getParentLogger() throws SQLFeatureNotSupportedException {
                    throw new SQLFeatureNotSupportedException();
                }
            }
            """.trimIndent()

        val SOURCE =
            """
            package p
            $IMPORTS
            import java.sql.*

            class FakeDriver : Driver {
                override fun connect(url: String?, info: java.util.Properties?): Connection? = null
                override fun acceptsURL(url: String?) = url?.startsWith("jdbc:fake:") == true
                override fun getPropertyInfo(url: String?, info: java.util.Properties?) = arrayOf<DriverPropertyInfo>()
                override fun getMajorVersion() = 1
                override fun getMinorVersion() = 0
                override fun jdbcCompliant() = false
                override fun getParentLogger(): java.util.logging.Logger = throw SQLFeatureNotSupportedException()

                // JDBC 4 drivers register themselves when their class initialises.
                companion object {
                    init {
                        DriverManager.registerDriver(FakeDriver()) {
                            val count = System.getProperty("$DEREGISTERED")?.toInt() ?: 0
                            System.setProperty("$DEREGISTERED", (count + 1).toString())
                        }
                    }
                }
            }

            class DriverTest {
                @Test fun findsTheDriver() =
                    assertEquals("p.FakeDriver", DriverManager.getDriver("jdbc:fake:db").javaClass.name)
            }
            """.trimIndent()
    }
}
