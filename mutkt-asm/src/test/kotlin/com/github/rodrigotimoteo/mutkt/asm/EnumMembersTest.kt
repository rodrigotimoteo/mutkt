package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileJava
import com.github.rodrigotimoteo.mutkt.testing.compileKotlin
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.objectweb.asm.Opcodes.INVOKEVIRTUAL
import org.objectweb.asm.tree.LineNumberNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.MethodNode
import org.objectweb.asm.tree.VarInsnNode

private const val JAVA_SOURCE = """
public enum Tab {
    HOME("h", 1), SEARCH("s", 2) { @Override int weight() { return 9; } };
    private final String key;
    private final int order;
    Tab(String key, int order) { this.key = key; this.order = order * 2; }
    int weight() { return order + 1; }
    static Tab byKey(String k) { for (Tab t : values()) if (t.key.equals(k)) return t; return valueOf(k); }
    static Tab[] values(int n) { return java.util.Arrays.copyOf(values(), n + 1); }
}
"""

private const val KOTLIN_SOURCE = """
enum class Tab(val key: String, order: Int) {
    HOME("h", 1), SEARCH("s", 2) { override fun weight() = 9 };
    val order = order * 2
    open fun weight() = order + 1
    fun values(n: Int): List<Tab> = entries.take(n + 1)
    companion object { fun byKey(k: String) = entries.firstOrNull { it.key == k } ?: valueOf(k) }
}
"""

private const val VALUE_OF = "valueOf(Ljava/lang/String;)LTab;"

class EnumMembersTest {
    private val compiled =
        mapOf(
            "java" to compileJava(JAVA_SOURCE, "Tab.java"),
            "kotlin" to compileKotlin(KOTLIN_SOURCE),
        )

    private fun tab(compiler: String) = compiled.getValue(compiler).getValue("Tab")

    private fun methodsWithSites(bytes: ByteArray) =
        Operators.all
            .flatMap { discover(bytes, it) }
            .map { it.methodName + it.descriptor }
            .toSet()

    // javac gives values() and valueOf the line of the enum declaration, so the line-less rule cannot see them.
    @Test
    fun `javac's generated members carry the declaration line`() {
        val generated = parse(tab("java")).methods.filter { it.name + it.desc in setOf("values()[LTab;", VALUE_OF) }

        assertEquals(2, generated.size)
        assertTrue(generated.all { m -> m.instructions.any { it is LineNumberNode } })
    }

    @ParameterizedTest
    @ValueSource(strings = ["java", "kotlin"])
    fun `generated enum members have no sites`(compiler: String) {
        val sites = methodsWithSites(tab(compiler))
        val generated = listOf("values()[LTab;", VALUE_OF, "getEntries()Lkotlin/enums/EnumEntries;", "\$values()[LTab;")

        assertEquals(emptyList<String>(), generated.filter { it in sites })
    }

    @ParameterizedTest
    @ValueSource(strings = ["java", "kotlin"])
    fun `user members of an enum keep their sites`(compiler: String) {
        val sites = methodsWithSites(tab(compiler))
        val overload = if (compiler == "java") "values(I)[LTab;" else "values(I)Ljava/util/List;"

        assertTrue(sites.containsAll(listOf("weight()I", overload)), "$sites")
    }

    @Test
    fun `a constant body and a static user method of a java enum keep their sites`() {
        assertTrue("byKey(Ljava/lang/String;)LTab;" in methodsWithSites(tab("java")))
        assertEquals(setOf("weight()I"), methodsWithSites(compiled.getValue("java").getValue("Tab\$1")))
    }

    // No compiler accepts a user valueOf(String) in an enum; the body is checked so another one stays mutated.
    @ParameterizedTest
    @ValueSource(strings = ["java", "kotlin"])
    fun `a valueOf with another body keeps its sites`(compiler: String) {
        val node = parse(tab(compiler))
        val load = node.methods.single { it.name + it.desc == VALUE_OF }.firstLoad()
        node.methods
            .single { it.name + it.desc == VALUE_OF }
            .instructions
            .insert(load, MethodInsnNode(INVOKEVIRTUAL, "java/lang/String", "trim", "()Ljava/lang/String;"))

        assertTrue(VALUE_OF in methodsWithSites(node.toBytes()))
    }

    private fun MethodNode.firstLoad() = instructions.first { it is VarInsnNode }
}
