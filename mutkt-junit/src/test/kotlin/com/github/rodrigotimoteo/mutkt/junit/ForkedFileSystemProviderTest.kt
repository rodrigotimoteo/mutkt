package com.github.rodrigotimoteo.mutkt.junit

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.Outcome
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

// A project's NIO file system provider (jimfs) is found by FileSystemProvider.installedProviders, which reads the
// system class loader's service files once per JVM (ADR 0014).
@Timeout(value = 120, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ForkedFileSystemProviderTest {
    @TempDir
    lateinit var dir: Path

    private var executor: ForkedTestExecutor? = null

    @AfterEach
    fun closeExecutor() {
        executor?.close()
    }

    private fun pool(): ForkedTestExecutor {
        val test =
            "class CalcTest { @Test fun adds() { " +
                "assertEquals(\"/provided\", java.nio.file.Path.of(java.net.URI(\"fake:///x\")).toString()); " +
                "assertEquals(5, Calc().add(2, 3)) } }"
        val settings = forkSettingsFor(dir, test)
        writeClasses(settings.projectClassDir, PROVIDER.map { ClassFile(it.key, it.value) })
        val services = Files.createDirectories(settings.projectClassDir.resolve("META-INF/services"))
        Files.writeString(services.resolve("java.nio.file.spi.FileSystemProvider"), "fake.FakeProvider\n")
        return ForkedTestExecutor(settings).also { executor = it }
    }

    @Test
    fun `the baseline finds the project's provider`() {
        assertEquals(Outcome.Survived, pool().baseline(60.seconds, null).outcome)
    }

    // The JDK keeps the providers it found for the JVM's life, so no later run may inherit an earlier run's.
    @Test
    fun `a child that served a provider is not reused`() {
        val pool = pool()
        assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
        assertEquals(Outcome.Survived, pool.run(mutantOf(), mutantBytes(CALC), 60.seconds))
        assertEquals(2, pool.startedChildren)
    }

    private companion object {
        val PROVIDER =
            compileKotlin(
                """
                package fake

                import java.net.URI
                import java.nio.file.Path
                import java.nio.file.spi.FileSystemProvider

                class FakeProvider : FileSystemProvider() {
                    override fun getScheme() = "fake"

                    override fun getPath(uri: URI): Path = Path.of("/provided")

                    override fun newFileSystem(uri: URI, env: MutableMap<String, *>) = TODO()
                    override fun getFileSystem(uri: URI) = TODO()
                    override fun newByteChannel(path: Path, options: MutableSet<out java.nio.file.OpenOption>,
                        vararg attrs: java.nio.file.attribute.FileAttribute<*>) = TODO()
                    override fun newDirectoryStream(dir: Path, filter: java.nio.file.DirectoryStream.Filter<in Path>) = TODO()
                    override fun createDirectory(dir: Path, vararg attrs: java.nio.file.attribute.FileAttribute<*>) = TODO()
                    override fun delete(path: Path) = TODO()
                    override fun copy(source: Path, target: Path, vararg options: java.nio.file.CopyOption) = TODO()
                    override fun move(source: Path, target: Path, vararg options: java.nio.file.CopyOption) = TODO()
                    override fun isSameFile(path: Path, path2: Path) = TODO()
                    override fun isHidden(path: Path) = TODO()
                    override fun getFileStore(path: Path) = TODO()
                    override fun checkAccess(path: Path, vararg modes: java.nio.file.AccessMode) = TODO()
                    override fun <V : java.nio.file.attribute.FileAttributeView> getFileAttributeView(
                        path: Path, type: Class<V>, vararg options: java.nio.file.LinkOption) = TODO()
                    override fun <A : java.nio.file.attribute.BasicFileAttributes> readAttributes(
                        path: Path, type: Class<A>, vararg options: java.nio.file.LinkOption) = TODO()
                    override fun readAttributes(
                        path: Path, attributes: String, vararg options: java.nio.file.LinkOption) = TODO()
                    override fun setAttribute(
                        path: Path, attribute: String, value: Any, vararg options: java.nio.file.LinkOption) = TODO()
                }
                """.trimIndent(),
            )
    }
}
