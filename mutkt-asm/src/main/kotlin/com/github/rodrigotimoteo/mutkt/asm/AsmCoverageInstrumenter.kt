package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.application.port.ClassFile
import com.github.rodrigotimoteo.mutkt.application.port.CoverageInstrumenter
import com.github.rodrigotimoteo.mutkt.application.port.Instrumented
import com.github.rodrigotimoteo.mutkt.application.port.Probe
import com.github.rodrigotimoteo.mutkt.domain.Mutant
import com.github.rodrigotimoteo.mutkt.domain.MutantId
import org.objectweb.asm.ClassTooLargeException
import org.objectweb.asm.LimitExceededException
import org.objectweb.asm.MethodTooLargeException
import org.objectweb.asm.Opcodes.ACC_ANNOTATION
import org.objectweb.asm.Opcodes.V1_8
import org.objectweb.asm.tree.AbstractInsnNode
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.MethodNode

/**
 * ASM [CoverageInstrumenter]: sets a probe right before the instructions each mutant changes (finally copies
 * included), so a hit means execution reached the site, and one on entry to every method of every class, so a hit
 * means execution reached the class (the last slot of its probe array, shared by all its methods). Mutants that change
 * the same instructions share a probe.
 * Each class fetches its probe array from [registry], the binary name of a class on the test JVM's system class path
 * with a public static `probes(String className, int size): boolean[]`. [classpath] is the lookup given to
 * [AsmMutantGenerator], so sites and frames resolve the same way.
 *
 * Classes without code, annotation interfaces (reflection reads an annotation's methods as its members), interfaces
 * older than Java 8 (which cannot hold the private accessor) and classes whose probes would push a method or the class
 * over a JVM size limit (or whose frames need a type [classpath] does not know, or more computation than ASM allows)
 * stay uninstrumented and are listed as unprobed, as is a class without mutants that fails to rewrite. Mutants in a
 * `lazy { }` created while a class initialises are listed as run-once: that body runs once per JVM, so a hit names
 * only the first test class that read the property and tells only whether the baseline ran it.
 */
public class AsmCoverageInstrumenter(
    private val registry: String,
    private val classpath: (String) -> ByteArray?,
) : CoverageInstrumenter {
    override fun instrument(
        classes: List<ClassFile>,
        mutants: List<Mutant>,
    ): Instrumented {
        val byName = classes.associate { it.name to it.bytes }
        val hierarchy = hierarchyOf(byName, classpath)
        val templates = InlineTemplates.of(hierarchy, classes)
        val once = inLazyInitialiser(byName)
        val sited = mutants.groupBy { it.className }
        for ((name, inClass) in sited) require(name in byName) { "No class $name for mutant ${inClass.first().id}" }
        val probed =
            byName.toSortedMap().mapValues { (name, bytes) ->
                probed(name, bytes, sited[name].orEmpty(), hierarchy, templates)
            }
        val done = probed.values.filterNotNull()
        val probes = done.flatMap { it.second.entries }.associate { it.key to it.value }
        return Instrumented(
            classes = done.map { it.first },
            probes = probes,
            unprobed = probed.filterValues { it == null }.keys,
            runOnce = mutants.filter { it.id in probes && once(it) }.mapTo(HashSet()) { it.id },
        )
    }

    // Null when the class cannot be probed. A class without mutants that fails to rewrite for any reason keeps its
    // original bytes: only its reach is lost, not the coverage of every other class.
    @Suppress("TooGenericExceptionCaught")
    private fun probed(
        name: String,
        bytes: ByteArray,
        mutants: List<Mutant>,
        hierarchy: Hierarchy,
        templates: InlineTemplates,
    ): Pair<ClassFile, Map<MutantId, Probe>>? =
        try {
            rewrite(name, parse(bytes), mutants, hierarchy, templates)
        } catch (e: Exception) {
            if (mutants.isEmpty() || e.isProbeLimit()) null else throw e
        }

    private fun rewrite(
        name: String,
        node: ClassNode,
        mutants: List<Mutant>,
        hierarchy: Hierarchy,
        templates: InlineTemplates,
    ): Pair<ClassFile, Map<MutantId, Probe>>? {
        val entries = node.methods.filter { it.instructions.size() > 0 }
        if (entries.isEmpty() || !node.canHoldProbes()) return null
        val (probes, sites) = siteProbes(name, node, mutants, hierarchy, templates)
        // Every method sets the one last slot, after the site probes: reach is per class, and a mutant's probe does not
        // depend on how many methods its class has.
        entries.forEach { it.insertEntryProbe(node, sites) }
        node.addProbeArray(registry, name, sites + 1)
        return ClassFile(name, HierarchyClassWriter(hierarchy).also(node::accept).toByteArray()) to probes
    }

    // Inserts one probe per distinct site of [mutants]; each mutant's probe and how many were inserted.
    private fun siteProbes(
        name: String,
        node: ClassNode,
        mutants: List<Mutant>,
        hierarchy: Hierarchy,
        templates: InlineTemplates,
    ): Pair<Map<MutantId, Probe>, Int> {
        if (mutants.isEmpty()) return emptyMap<MutantId, Probe>() to 0
        val cls = node.info(hierarchy)
        // Found before any probe goes in, since inserting shifts what the operators would see.
        val spots = LinkedHashMap<Pair<MethodNode, List<AbstractInsnNode>>, Int>()
        val probes =
            mutants.associate { mutant ->
                val id = mutant.id
                val located =
                    node.locate(
                        operatorOf(mutant),
                        cls,
                        templates,
                        id.methodName,
                        id.methodDescriptor,
                        id.ordinal,
                    )
                val spot = located.method to located.sites.map { it.instruction }
                mutant.id to Probe(name, spots.getOrPut(spot) { spots.size })
            }
        spots.forEach { (spot, index) -> spot.first.insertProbe(node, spot.second, index) }
        return probes to spots.size
    }

    private fun Exception.isProbeLimit() =
        this is MethodTooLargeException ||
            this is ClassTooLargeException ||
            this is LimitExceededException ||
            this is UnresolvedTypeException

    private fun operatorOf(mutant: Mutant): Operator =
        requireNotNull(Operators.all.firstOrNull { it.id == mutant.operator }) {
            "Unknown operator ${mutant.operator} of mutant ${mutant.id}"
        }
}

// An annotation's methods are its members to reflection; an interface's private accessor needs Java 8.
private fun ClassNode.canHoldProbes() =
    access and ACC_ANNOTATION == 0 && (!isInterface || version and CLASS_MAJOR >= V1_8)

// ClassNode.version keeps the minor version in its high 16 bits.
private const val CLASS_MAJOR = 0xFFFF
