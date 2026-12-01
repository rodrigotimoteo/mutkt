package com.github.rodrigotimoteo.mutkt.testing

import androidx.compose.compiler.plugins.kotlin.ComposePluginRegistrar
import androidx.compose.runtime.Composer
import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.KSerializer
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.parcelize.ParcelizeComponentRegistrar
import org.jetbrains.kotlinx.serialization.compiler.extensions.SerializationComponentRegistrar
import java.nio.file.Files
import java.nio.file.Path

private fun binaryName(
    root: Path,
    classFile: Path,
) = root
    .relativize(classFile)
    .toString()
    .removeSuffix(".class")
    .replace('/', '.')

/**
 * Compiles [source] (as file [fileName]) with the real Kotlin compiler; returns class bytes by binary name.
 * With [inheritClassPath] the caller's classpath is visible to the source (e.g. Jupiter annotations); [classpath]
 * adds jars or class directories, such as classes compiled by an earlier call; [kotlincArguments] go to kotlinc as
 * written (e.g. `-Xjvm-default=all`).
 */
@OptIn(ExperimentalCompilerApi::class)
fun compileKotlin(
    source: String,
    inheritClassPath: Boolean = false,
    fileName: String = "Source.kt",
    classpath: List<Path> = emptyList(),
    kotlincArguments: List<String> = emptyList(),
): Map<String, ByteArray> =
    compile(SourceFile.kotlin(fileName, source)) {
        this.inheritClassPath = inheritClassPath
        classpaths = classpath.map(Path::toFile)
        this.kotlincArguments = kotlincArguments
    }

/** Compiles [source] like [compileKotlin], through the Compose compiler plugin and against the Compose runtime. */
@OptIn(ExperimentalCompilerApi::class)
fun compileCompose(source: String): Map<String, ByteArray> =
    compile(SourceFile.kotlin("Source.kt", source)) {
        classpaths = listOf(codeSourceOf(Composer::class.java).toFile())
        compilerPluginRegistrars = listOf(ComposePluginRegistrar())
    }

/** Compiles [source] like [compileKotlin], through the kotlinx.serialization plugin and against its runtime. */
@OptIn(ExperimentalCompilerApi::class)
fun compileSerializable(source: String): Map<String, ByteArray> =
    compile(SourceFile.kotlin("Source.kt", source)) {
        classpaths = listOf(codeSourceOf(KSerializer::class.java).toFile())
        compilerPluginRegistrars = listOf(SerializationComponentRegistrar())
    }

/**
 * Compiles [source] like [compileKotlin], through the kotlin-parcelize plugin, against its runtime and stubs of
 * `android.os.Parcel`/`Parcelable` (left out of the result).
 */
@OptIn(ExperimentalCompilerApi::class)
fun compileParcelize(source: String): Map<String, ByteArray> =
    compile(SourceFile.kotlin("Source.kt", source)) {
        sources = sources + androidOsStubs
        classpaths = listOf(codeSourceOf(Parcelize::class.java).toFile())
        compilerPluginRegistrars = listOf(ParcelizeComponentRegistrar())
    }.filterKeys { !it.startsWith("android.") }

/** Compiles the Java [source] (as file [fileName], named after its public class) with javac, like [compileKotlin]. */
@OptIn(ExperimentalCompilerApi::class)
fun compileJava(
    source: String,
    fileName: String,
): Map<String, ByteArray> = compile(SourceFile.java(fileName, source)) {}

@OptIn(ExperimentalCompilerApi::class)
private fun compile(
    source: SourceFile,
    configure: KotlinCompilation.() -> Unit,
): Map<String, ByteArray> {
    val workDir = Files.createTempDirectory("mutkt-kotlin")
    try {
        val result =
            KotlinCompilation()
                .apply {
                    workingDir = workDir.toFile()
                    sources = listOf(source)
                    jvmTarget = "17"
                    verbose = false
                    configure()
                }.compile()
        check(result.exitCode == KotlinCompilation.ExitCode.OK) { "Kotlin compilation failed: ${result.messages}" }
        val root = result.outputDirectory.toPath()
        return Files.walk(root).use { paths ->
            paths
                .filter { it.toString().endsWith(".class") }
                .toList()
                .associate { binaryName(root, it) to Files.readAllBytes(it) }
        }
    } finally {
        workDir.toFile().deleteRecursively()
    }
}
