package org.osb.scanner.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes a minimal but structurally valid DEX file for tests: header, string_ids,
 * type_ids, class_defs and string data. Written from the DEX format description,
 * independently of DexTypeReader.
 */
class DexBuilder {
    private val strings = ArrayList<String>()
    private val typeStringIdx = ArrayList<Int>()
    private val definedTypeIdx = ArrayList<Int>()

    /** Adds a type to the type table and optionally gives it a class definition. Returns its type index. */
    fun type(descriptor: String, defined: Boolean = false): Int {
        var s = strings.indexOf(descriptor)
        if (s < 0) {
            strings.add(descriptor)
            s = strings.lastIndex
        }
        var t = typeStringIdx.indexOf(s)
        if (t < 0) {
            typeStringIdx.add(s)
            t = typeStringIdx.lastIndex
        }
        if (defined && t !in definedTypeIdx) definedTypeIdx.add(t)
        return t
    }

    /** Adds a string that is not a type descriptor (a method name, say). */
    fun plainString(value: String) {
        if (strings.indexOf(value) < 0) strings.add(value)
    }

    /**
     * @param version three-digit DEX version; 041 writes the container header (0x78 bytes).
     * @param containerExtra bytes added to container_size, to imitate a container with more logical DEX files.
     */
    fun build(version: String = "035", containerExtra: Int = 0): ByteArray {
        val header = if (version.toInt() >= 41) CONTAINER_HEADER else HEADER
        val stringCount = strings.size
        val typeCount = typeStringIdx.size
        val classCount = definedTypeIdx.size

        val stringIdsOff = header
        val typeIdsOff = stringIdsOff + 4 * stringCount
        val classDefsOff = typeIdsOff + 4 * typeCount
        val dataOff = classDefsOff + 32 * classCount

        val data = ByteArrayOutputStream()
        val stringOffsets = IntArray(stringCount)
        strings.forEachIndexed { i, s ->
            stringOffsets[i] = dataOff + data.size()
            val bytes = s.toByteArray(Charsets.UTF_8)
            writeUleb128(data, s.length) // utf16 length (equal to char count for the ASCII used in tests)
            data.write(bytes)
            data.write(0)
        }

        val total = dataOff + data.size()
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("dex\n$version\u0000".toByteArray(Charsets.ISO_8859_1))
        buf.putInt(8, 0) // checksum (not verified by the reader)
        buf.putInt(32, total) // file_size
        buf.putInt(36, header) // header_size
        buf.putInt(40, 0x12345678) // endian_tag
        buf.putInt(56, stringCount)
        buf.putInt(60, if (stringCount == 0) 0 else stringIdsOff)
        buf.putInt(64, typeCount)
        buf.putInt(68, if (typeCount == 0) 0 else typeIdsOff)
        buf.putInt(96, classCount)
        buf.putInt(100, if (classCount == 0) 0 else classDefsOff)
        buf.putInt(104, data.size()) // data_size
        buf.putInt(108, dataOff) // data_off
        if (header == CONTAINER_HEADER) {
            buf.putInt(112, total + containerExtra) // container_size
            buf.putInt(116, 0) // header_offset
        }

        stringOffsets.forEachIndexed { i, off -> buf.putInt(stringIdsOff + 4 * i, off) }
        typeStringIdx.forEachIndexed { i, s -> buf.putInt(typeIdsOff + 4 * i, s) }
        definedTypeIdx.forEachIndexed { i, t ->
            val base = classDefsOff + 32 * i
            buf.putInt(base, t) // class_idx
            buf.putInt(base + 4, 1) // access_flags: public
            buf.putInt(base + 8, -1) // superclass_idx: NO_INDEX
            buf.putInt(base + 12, 0) // interfaces_off
            buf.putInt(base + 16, -1) // source_file_idx: NO_INDEX
        }
        buf.position(dataOff)
        buf.put(data.toByteArray())
        return buf.array()
    }

    private fun writeUleb128(out: ByteArrayOutputStream, value: Int) {
        var v = value
        while (true) {
            val low = v and 0x7f
            v = v ushr 7
            if (v == 0) {
                out.write(low)
                return
            }
            out.write(low or 0x80)
        }
    }

    companion object {
        const val HEADER = 0x70
        const val CONTAINER_HEADER = 0x78

        fun putInt(dex: ByteArray, offset: Int, value: Int): ByteArray {
            val copy = dex.copyOf()
            ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN).putInt(offset, value)
            return copy
        }
    }
}
