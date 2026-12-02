package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ReportedSourceFileTest {
    private val classes =
        compileKotlin(
            """
            import kotlinx.coroutines.flow.Flow
            import kotlinx.coroutines.flow.map

            interface Callback { fun call(x: Int): Int }
            inline fun callback(crossinline f: (Int) -> Int): Callback =
                object : Callback { override fun call(x: Int): Int = f(x) }

            fun doubled(f: Flow<Int>): Flow<Int> = f.map { it * 2 }
            fun byLength(): Comparator<String> = compareBy { it.length }
            fun made(n: Int) = callback { it + n }
            """.trimIndent(),
            inheritClassPath = true,
        )
    private val files = classes.map { (name, bytes) -> ClassFile(name, bytes) }
    private val generator = AsmMutantGenerator(::error, ::systemClass).also { it.discover(files, files) }

    private fun systemClass(internalName: String) =
        ClassLoader.getSystemResourceAsStream("$internalName.class")?.use { it.readBytes() }

    private fun reported() = files.associate { it.name to generator.sourceFile(it) }

    @Test
    fun `a class regenerated for an inline function is not placed in any file`() {
        val regenerated = classes.keys.filter { "\$\$inlined\$" in it }

        assertEquals(true, regenerated.any { "map" in it } && regenerated.any { "compareBy" in it })
        assertEquals(regenerated.associateWith { null }, reported().filterKeys { it in regenerated })
    }

    @Test
    fun `a class declared in an inline function is not placed in any file`() {
        val template = classes.keys.single { it.startsWith("SourceKt\$callback") }

        assertEquals(null, reported().getValue(template))
    }

    @Test
    fun `the project's own classes name the file they were compiled from`() {
        assertEquals("Source.kt", reported().getValue("SourceKt"))
        assertEquals("Source.kt", reported().getValue("Callback"))
    }
}
