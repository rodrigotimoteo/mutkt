package com.github.rodrigotimoteo.mutkt.asm.operators

import com.github.rodrigotimoteo.mutkt.asm.Hierarchy
import com.github.rodrigotimoteo.mutkt.asm.Operator
import com.github.rodrigotimoteo.mutkt.asm.discover
import com.github.rodrigotimoteo.mutkt.asm.mutate
import com.github.rodrigotimoteo.mutkt.testing.buildClass
import com.github.rodrigotimoteo.mutkt.testing.compileJava
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import com.github.rodrigotimoteo.mutkt.testing.loadAndInvoke
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.objectweb.asm.ClassReader
import org.objectweb.asm.Opcodes.ACC_STATIC
import org.objectweb.asm.Opcodes.ASM9
import org.objectweb.asm.Opcodes.BIPUSH
import org.objectweb.asm.Opcodes.ICONST_0
import org.objectweb.asm.Opcodes.ICONST_1
import org.objectweb.asm.Opcodes.ILOAD
import org.objectweb.asm.Opcodes.IRETURN
import org.objectweb.asm.Opcodes.ISTORE
import org.objectweb.asm.Opcodes.JSR
import org.objectweb.asm.Opcodes.LRETURN
import org.objectweb.asm.Opcodes.RET
import org.objectweb.asm.Opcodes.SIPUSH
import org.objectweb.asm.tree.InsnNode
import org.objectweb.asm.tree.JumpInsnNode
import org.objectweb.asm.tree.LabelNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode
import org.objectweb.asm.util.CheckClassAdapter
import java.io.PrintWriter
import java.io.StringWriter

private const val JAVA = "Returns"
private const val KOTLIN = "SourceKt"

private val JAVA_SOURCE =
    """
    import java.util.Collections;
    import java.util.List;

    public class Returns {
        static int sink;
        public static long zero() { return 0; }
        public static long zeroAfterFinally(int x) { try { return 0; } finally { sink = x; } }
        public long zeroInSync() { synchronized (this) { return 0; } }
        public static double zeroLocal() { double r = 0; sink = 1; return r; }
        public static long reassigned(long a) { long r = 0; r = a; return r; }
        public static int incremented() { int r = 0; r++; return r; }
        public static long valueAfterFinally(long a) { try { return a; } finally { sink = 1; } }
        public static long either(boolean b) { return b ? 0 : 0; }
        public static double negativeZero() { return -0.0; }
        public static Object nullInSync(Object lock) { synchronized (lock) { return null; } }
        public static Object valueInSync(Object lock) { synchronized (lock) { return lock; } }
        public static boolean falseAfterFinally(int x) { try { return false; } finally { sink = x; } }
        public static List<String> emptyAfterFinally(int x) { try { return Collections.emptyList(); } finally { sink = x; } }
        public static int[] noIntsAfterFinally(int x) { try { return new int[0]; } finally { sink = x; } }
    }
    """.trimIndent()

private val KOTLIN_SOURCE =
    """
    val lock = Any()
    var sink = 0
    fun syncZero(): Long = synchronized(lock) { 0L }
    fun finallyZero(x: Int): Long { try { return 0L } finally { sink = x } }
    fun tryZero(x: Int): Double = try { 0.0 } finally { sink = x }
    fun localZero(x: Int): Int { val r = 0; sink = x; return r }
    fun syncValue(a: Long): Long = synchronized(lock) { a }
    fun syncNull(): Any? = synchronized(lock) { null }
    fun syncFalse(): Boolean = synchronized(lock) { false }
    fun syncEmpty(): List<Int> = synchronized(lock) { emptyList() }
    fun syncList(): List<Int> = synchronized(lock) { listOf(1) }
    """.trimIndent()

class AlreadyReturnedValueTest {
    private val compiled =
        mapOf(
            JAVA to compileJava(JAVA_SOURCE, "Returns.java"),
            KOTLIN to compileKotlin(KOTLIN_SOURCE),
        )
    private val noLookup: Hierarchy = { null }

    private fun sites(
        op: Operator,
        cls: String,
        method: String,
    ) = discover(compiled.getValue(cls).getValue(cls), op).filter { it.methodName == method }

    private fun mutant(
        op: Operator,
        cls: String,
        method: String,
    ): Map<String, ByteArray> {
        val classes = compiled.getValue(cls)
        val mutated = mutate(classes.getValue(cls), op, sites(op, cls, method).single(), noLookup)
        assertEquals("", verify(mutated), "$cls.$method")
        return classes + (cls to mutated)
    }

    private fun verify(bytes: ByteArray) =
        StringWriter().also { CheckClassAdapter.verify(ClassReader(bytes), false, PrintWriter(it)) }.toString()

    @ParameterizedTest
    @CsvSource(
        "Returns, zero",
        "Returns, zeroAfterFinally",
        "Returns, zeroInSync",
        "Returns, zeroLocal",
        "SourceKt, syncZero",
        "SourceKt, finallyZero",
        "SourceKt, tryZero",
        "SourceKt, localZero",
    )
    fun `a zero that reaches the return through a finally body, a lock release or a local is not a site`(
        cls: String,
        method: String,
    ) {
        assertEquals(emptyList<Any>(), sites(ReturnValsOperator, cls, method))
    }

    @Test
    fun `a value that may not be zero stays a return-vals site`() {
        val cases =
            listOf(
                Triple(JAVA, "reassigned", 5L),
                Triple(JAVA, "valueAfterFinally", 5L),
                Triple(KOTLIN, "syncValue", 5L),
            )
        cases.forEach { (cls, method, argument) ->
            assertEquals(5L, loadAndInvoke(compiled.getValue(cls), cls, method, argument), method)
            assertEquals(0L, loadAndInvoke(mutant(ReturnValsOperator, cls, method), cls, method, argument), method)
        }
        assertEquals(1, loadAndInvoke(compiled.getValue(JAVA), JAVA, "incremented"))
        assertEquals(0, loadAndInvoke(mutant(ReturnValsOperator, JAVA, "incremented"), JAVA, "incremented"))
        // Both arms are zero, but they merge before the return, which the walk does not follow.
        assertEquals(1, sites(ReturnValsOperator, JAVA, "either").size)
    }

    @Test
    fun `negative zero is not zero`() {
        val mutated = loadAndInvoke(mutant(ReturnValsOperator, JAVA, "negativeZero"), JAVA, "negativeZero")

        assertEquals(-0.0, loadAndInvoke(compiled.getValue(JAVA), JAVA, "negativeZero"))
        assertEquals(0.0, mutated)
    }

    @Test
    fun `zero pushed by BIPUSH, SIPUSH or LDC is not a site`() {
        val pushes =
            listOf(
                buildClass("B", "f") { visitIntInsn(BIPUSH, 0).also { visitInsn(IRETURN) } },
                buildClass("S", "f") { visitIntInsn(SIPUSH, 0).also { visitInsn(IRETURN) } },
                buildClass("L", "f", "()J") { visitLdcInsn(0L).also { visitInsn(LRETURN) } },
            )
        val one = buildClass("O", "f") { visitIntInsn(BIPUSH, 1).also { visitInsn(IRETURN) } }

        pushes.forEach { assertEquals(emptyList<Any>(), discover(it, ReturnValsOperator)) }
        assertEquals(1, discover(one, ReturnValsOperator).size)
    }

    @Test
    fun `a null already returned is not a null-returns site`() {
        val lock = Any()

        assertEquals(emptyList<Any>(), sites(NullReturnsOperator, JAVA, "nullInSync"))
        assertEquals(emptyList<Any>(), sites(NullReturnsOperator, KOTLIN, "syncNull"))
        assertEquals(null, loadAndInvoke(mutant(NullReturnsOperator, JAVA, "valueInSync"), JAVA, "valueInSync", lock))
    }

    @Test
    fun `a boolean already returned is a site only for the other constant`() {
        listOf(JAVA to "falseAfterFinally", KOTLIN to "syncFalse").forEach { (cls, method) ->
            val arguments = if (cls == JAVA) arrayOf<Any?>(1) else emptyArray()

            assertEquals(emptyList<Any>(), sites(FalseReturnsOperator, cls, method), method)
            assertEquals(true, loadAndInvoke(mutant(TrueReturnsOperator, cls, method), cls, method, *arguments))
        }
    }

    @Test
    fun `an empty value already returned is not an empty-returns site`() {
        listOf(JAVA to "emptyAfterFinally", JAVA to "noIntsAfterFinally", KOTLIN to "syncEmpty").forEach { (cls, m) ->
            assertEquals(emptyList<Any>(), sites(EmptyReturnsOperator, cls, m), m)
        }
        assertEquals(
            emptyList<Int>(),
            loadAndInvoke(mutant(EmptyReturnsOperator, KOTLIN, "syncList"), KOTLIN, "syncList"),
        )
    }

    // Neither compiler emits JSR (class files from Java 6 on reject it), so this pre-Java 6 finally is built by hand.
    @Test
    fun `the walk does not cross a subroutine call`() {
        val subroutine = LabelNode()
        val method = MethodNode(ASM9, ACC_STATIC, "f", "()I", null, null)
        val ret = InsnNode(IRETURN)
        listOf(
            InsnNode(ICONST_0),
            VarInsnNode(ISTORE, 0),
            JumpInsnNode(JSR, subroutine),
            VarInsnNode(ILOAD, 0),
            ret,
            subroutine,
            VarInsnNode(ISTORE, 1),
            InsnNode(ICONST_1),
            VarInsnNode(ISTORE, 0),
            VarInsnNode(RET, 1),
        ).forEach(method.instructions::add)

        assertEquals(null, ReturnedValues(method).pusher(ret))
    }
}
