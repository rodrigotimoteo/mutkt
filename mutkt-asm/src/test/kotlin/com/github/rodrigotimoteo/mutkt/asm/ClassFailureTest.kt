package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.domain.OperatorId
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.TableSwitchInsnNode

class ClassFailureTest {
    private val compiled =
        compileKotlin(
            """
            class Fine { fun add(a: Int, b: Int) = a + b }
            class Odd { fun add(a: Int, b: Int) = a + b }
            """.trimIndent(),
        )
    private val fine = ClassFile("Fine", compiled.getValue("Fine"))
    private val odd = ClassFile("Odd", compiled.getValue("Odd"))
    private val skipped = mutableListOf<String>()

    // `add` is iload_1, iload_2, iadd, ireturn; a goto 32767 bytes ahead leaves ASM's reader no label to put there.
    private fun withJumpOutOfCode(file: ClassFile): ClassFile {
        val bytes = file.bytes.copyOf()
        val at = bytes.indices.first { i -> ADD.indices.all { bytes[i + it] == ADD[it] } } + 1
        GOTO_FAR.forEachIndexed { i, b -> bytes[at + i] = b }
        return ClassFile(file.name, bytes)
    }

    private fun generator(vararg operators: Operator) =
        AsmMutantGenerator(operators.toList().ifEmpty { Operators.defaults }, skipped::add) { null }

    // Stands for an operator that cannot handle a shape of bytecode it has not met.
    private object FailsOnOdd : Operator {
        override val id = OperatorId("toy-fails-on-odd")

        override fun sites(
            method: MethodNode,
            cls: ClassInfo,
        ): List<Site> =
            method.instructions
                .filter { it.opcode == Opcodes.IADD }
                .map {
                    check(cls.internalName != "Odd") { "unexpected shape in ${method.name}" }
                    Site(it, "iadd -> isub")
                }

        override fun apply(
            method: MethodNode,
            site: Site,
        ) = method.instructions.set(site.instruction, InsnNode(Opcodes.ISUB))
    }

    // Stands for a broken operator: the switch jumps back to the method start with a stack of another height, which
    // ASM only notices when it computes the frames, with an ArrayIndexOutOfBoundsException from Frame.merge.
    private object JumpsBackWithOtherStack : Operator {
        override val id = OperatorId("toy-jumps-back-with-other-stack")

        override fun sites(
            method: MethodNode,
            cls: ClassInfo,
        ): List<Site> = method.instructions.filter { it.opcode == Opcodes.IADD }.map { Site(it, "iadd -> switch") }

        override fun apply(
            method: MethodNode,
            site: Site,
        ) {
            val start = LabelNode()
            method.instructions.insert(start)
            method.instructions.set(site.instruction, TableSwitchInsnNode(0, 0, start))
        }
    }

    @Test
    fun `a class ASM cannot read is skipped with its top frame while the others are mutated`() {
        val generator = generator()
        val classes = listOf(fine, withJumpOutOfCode(odd))

        val mutants = generator.discover(classes, classes)

        assertTrue(mutants.isNotEmpty() && mutants.all { it.className == "Fine" })
        val message = skipped.single()
        assertTrue(message.startsWith("Skipped Odd: ArrayIndexOutOfBoundsException: "), message)
        assertTrue("(at org.objectweb.asm.ClassReader." in message, message)
        assertEquals(listOf("Odd"), generator.skippedClasses)
    }

    @Test
    fun `a run whose every target class is skipped fails with one message`() {
        val classes = listOf(withJumpOutOfCode(odd))

        val error = assertThrows<IllegalStateException> { generator().discover(classes, classes) }

        assertTrue(error.message!!.startsWith("Every target class was skipped"), error.message)
    }

    @Test
    fun `an operator that fails on a class still ends the run`() {
        val classes = listOf(fine, odd)

        val error = assertThrows<IllegalStateException> { generator(FailsOnOdd).discover(classes, classes) }

        assertEquals("unexpected shape in add", error.message)
        assertEquals(emptyList<String>(), skipped)
    }

    @Test
    fun `an operator that makes ASM fail on a readable class still ends the run`() {
        val classes = listOf(fine)

        assertThrows<ArrayIndexOutOfBoundsException> {
            generator(JumpsBackWithOtherStack).discover(classes, classes)
        }

        assertEquals(emptyList<String>(), skipped)
    }

    @Test
    fun `an unreadable SMAP still ends the run`() {
        val smap = listOf("SMAP", "Fine.kt", "Kotlin", "*S Kotlin", "*F", "+ 1 Fine.kt", "Fine", "*L", "1-5", "*E")
        val node = parse(fine.bytes).also { it.sourceDebug = smap.joinToString("\n") }
        val classes = listOf(ClassFile("Fine", node.toBytes()), odd)

        val error = assertThrows<IllegalArgumentException> { generator().discover(classes, classes) }

        assertEquals("Unreadable SMAP line '1-5' in class Fine", error.message)
    }

    private companion object {
        val ADD = byteArrayOf(0x1b, 0x1c, 0x60, 0xac.toByte())
        val GOTO_FAR = byteArrayOf(0xa7.toByte(), 0x7f, 0xff.toByte())
    }
}
