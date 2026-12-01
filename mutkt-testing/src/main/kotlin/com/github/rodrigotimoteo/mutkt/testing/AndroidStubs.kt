package com.github.rodrigotimoteo.mutkt.testing

import com.tschuchort.compiletesting.SourceFile

// The android.os API the kotlin-parcelize plugin checks and calls, so its fixtures need no Android SDK.
internal val androidOsStubs =
    listOf(
        SourceFile.java(
            "Parcel.java",
            """
            package android.os;
            public final class Parcel {
                public void writeInt(int value) {}
                public int readInt() { return 0; }
                public void writeLong(long value) {}
                public long readLong() { return 0L; }
                public void writeDouble(double value) {}
                public double readDouble() { return 0.0; }
                public void writeString(String value) {}
                public String readString() { return null; }
                public void writeParcelable(Parcelable value, int flags) {}
                public <T extends Parcelable> T readParcelable(ClassLoader loader) { return null; }
            }
            """.trimIndent(),
        ),
        SourceFile.java(
            "Parcelable.java",
            """
            package android.os;
            public interface Parcelable {
                int PARCELABLE_WRITE_RETURN_VALUE = 1;
                int CONTENTS_FILE_DESCRIPTOR = 1;
                int describeContents();
                void writeToParcel(Parcel dest, int flags);
                interface Creator<T> {
                    T createFromParcel(Parcel source);
                    T[] newArray(int size);
                }
                interface ClassLoaderCreator<T> extends Creator<T> {
                    T createFromParcel(Parcel source, ClassLoader loader);
                }
            }
            """.trimIndent(),
        ),
    )
