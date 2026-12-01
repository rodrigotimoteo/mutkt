package com.github.rodrigotimoteo.mutkt.asm

import com.github.rodrigotimoteo.mutkt.testing.compileParcelize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val PARCEL = "Landroid/os/Parcel;"

class ParcelizeSkipRulesTest {
    // Output of the kotlin-parcelize plugin next to hand-written Parcelables; keys are "Class.name(desc)".
    private val classes =
        compileParcelize(
            """
            import android.os.Parcel
            import android.os.Parcelable
            import kotlinx.parcelize.Parceler
            import kotlinx.parcelize.Parcelize

            @Parcelize
            class Point(val x: Int, val label: String?) : Parcelable {
                fun twice() = x * 2
            }
            @Parcelize
            data class Line(val length: Long, val start: Point) : Parcelable {
                override fun describeContents(): Int = if (length > 0) 1 else 0
            }
            @Parcelize
            object Origin : Parcelable
            @Parcelize
            class Offset(val v: Int) : Parcelable {
                companion object : Parceler<Offset> {
                    override fun Offset.write(parcel: Parcel, flags: Int) = parcel.writeInt(v + 1)
                    override fun create(parcel: Parcel) = Offset(parcel.readInt() - 1)
                }
            }
            @Suppress("DEPRECATION")
            @kotlinx.android.parcel.Parcelize
            class Legacy(val v: Int) : Parcelable

            class Manual(val x: Int) : Parcelable {
                override fun writeToParcel(dest: Parcel, flags: Int) = dest.writeInt(x)
                override fun describeContents() = 0
                companion object CREATOR : Parcelable.Creator<Manual> {
                    override fun createFromParcel(source: Parcel) = Manual(source.readInt())
                    override fun newArray(size: Int) = arrayOfNulls<Manual>(size)
                }
            }
            class Nested(val x: Int) : Parcelable {
                override fun writeToParcel(dest: Parcel, flags: Int) = dest.writeInt(x + 1)
                override fun describeContents() = 1
                object Creator : Parcelable.Creator<Nested> {
                    override fun createFromParcel(source: Parcel) = Nested(source.readInt() - 1)
                    override fun newArray(size: Int) = arrayOfNulls<Nested>(size)
                }
            }
            """.trimIndent(),
        )

    private val mutable: Set<String> =
        classes.flatMapTo(mutableSetOf()) { (name, bytes) ->
            parse(bytes).mutableMethods(InlineTemplates(NoClasses)).map { "$name.${it.name}${it.desc}" }
        }

    private fun methodsOf(className: String) = parse(classes.getValue(className)).methods.map { it.name + it.desc }

    @Test
    fun `generated creators have no mutable methods`() {
        val creators = listOf("Point", "Line", "Origin", "Offset", "Legacy").map { "$it\$Creator" }

        assertTrue(creators.all { "newArray(I)[L${it.removeSuffix("\$Creator")};" in methodsOf(it) }, "fixture shapes")
        assertEquals(emptyList<String>(), mutable.filter { it.substringBefore('.') in creators })
    }

    // The plugin gives both the class's first and closing lines, so they escape the line-less member rule.
    @Test
    fun `generated writeToParcel and describeContents are skipped`() {
        val generated =
            listOf("Point", "Origin", "Offset", "Legacy").flatMap {
                listOf("$it.writeToParcel(${PARCEL}I)V", "$it.describeContents()I")
            } + "Line.writeToParcel(${PARCEL}I)V"

        assertTrue(generated.all { it.substringAfter('.') in methodsOf(it.substringBefore('.')) }, "fixture shapes")
        assertEquals(emptyList<String>(), generated.filter { it in mutable })
    }

    @Test
    fun `user code of a Parcelize class stays mutable`() {
        val user =
            listOf(
                "Point.twice()I",
                "Point.getX()I",
                "Line.describeContents()I",
                "Offset\$Companion.write(LOffset;${PARCEL}I)V",
                "Offset\$Companion.create($PARCEL)LOffset;",
                "Legacy.getV()I",
            )

        assertEquals(user, user.filter { it in mutable })
    }

    @Test
    fun `hand-written Parcelable implementations stay mutable`() {
        val user =
            listOf("Manual", "Nested").flatMap { listOf("$it.writeToParcel(${PARCEL}I)V", "$it.describeContents()I") } +
                listOf("Manual\$CREATOR", "Nested\$Creator").flatMap {
                    val outer = it.substringBefore('$')
                    listOf("$it.createFromParcel($PARCEL)L$outer;", "$it.newArray(I)[L$outer;")
                }

        assertEquals(user, user.filter { it in mutable })
    }
}
