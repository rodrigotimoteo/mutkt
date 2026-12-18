package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.generateProgram
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.TestFactory
import org.objectweb.asm.ClassReader
import org.objectweb.asm.util.CheckClassAdapter
import java.io.PrintWriter
import java.io.StringWriter

// Seeds that produced a counterexample are kept out of this list and recorded in the issue that found them.
private val SEEDS = (1L..40L)

// Properties of discovery over generated programs (MUTKT-462); INV-06, INV-07 and INV-09 in docs/invariants.md.
class GeneratedProgramsPropertyTest {
    private val stdlib: (String) -> ByteArray? = { type ->
        javaClass.classLoader.getResourceAsStream("$type.class")?.use { it.readBytes() }
    }

    private fun verifyLog(
        bytes: ByteArray,
        loader: ClassLoader,
    ) = StringWriter().also { CheckClassAdapter.verify(ClassReader(bytes), loader, false, PrintWriter(it)) }.toString()

    @TestFactory
    fun `mutants of generated programs have unique, stable, descriptor-bearing ids and verify`() =
        SEEDS.map { seed ->
            dynamicTest("seed $seed") {
                val program = generateProgram(seed)
                val classes = compileKotlin(program)
                val files = classes.map { (name, bytes) -> ClassFile(name, bytes) }
                val skipped = mutableListOf<String>()
                val generator = AsmMutantGenerator(skipped::add, stdlib)
                val mutants = generator.discover(files, files)
                val context = "seed $seed\n$program"

                assertTrue(skipped.isEmpty(), "$skipped\n$context")
                assertTrue(mutants.isNotEmpty(), context)
                assertEquals(mutants.size, mutants.map { it.id }.toSet().size, "ids are not unique\n$context")
                assertEquals(
                    mutants.map { it.id },
                    AsmMutantGenerator(::error, stdlib).discover(files, files).map { it.id },
                    "ids are not stable\n$context",
                )
                mutants.forEach {
                    assertTrue("${it.methodName}${it.methodDescriptor}" in it.id.toString(), "${it.id}\n$context")
                }
                val loader = projectLoader(classes)
                mutants.forEach {
                    assertEquals("", verifyLog(generator.materialize(it), loader), "${it.id} is invalid\n$context")
                }
            }
        }

    // Lets the verifier see the program's own types without them being on the test classpath.
    private fun projectLoader(classes: Map<String, ByteArray>) =
        object : ClassLoader(GeneratedProgramsPropertyTest::class.java.classLoader) {
            override fun findClass(name: String): Class<*> =
                classes[name]?.let { defineClass(name, it, 0, it.size) } ?: throw ClassNotFoundException(name)
        }
}
