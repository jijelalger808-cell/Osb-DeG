package org.osb.scanner.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

class DexFormatException(message: String) : Exception(message)

/**
 * Types of one DEX file whose descriptor matched the caller's filter.
 *
 * [defined] are types that have a class definition in this file.
 * [referencedOnly] appear in the type table but are not defined here.
 */
class DexTypes(val defined: List<String>, val referencedOnly: List<String>)

/**
 * Reads only the string, type and class-definition tables of a DEX file.
 * It never builds class graphs and never touches code items, so memory stays close
 * to the size of the file itself. All offsets from the file are bounds-checked.
 */
object DexTypeReader {

    private const val HEADER_SIZE = 0x70
    private const val ENDIAN_CONSTANT = 0x12345678
    private const val CLASS_DEF_SIZE = 32L

    // Versions documented in the AOSP DEX format: 035 (before Android 7) up to 041 (container
    // format, experimental in Android 16). Anything else is rejected instead of guessed at.
    private const val MIN_VERSION = 35
    private const val MAX_VERSION = 41
    private const val CONTAINER_VERSION = 41
    private const val CONTAINER_HEADER_SIZE = 0x78

    // Header field offsets
    private const val OFF_FILE_SIZE = 32
    private const val OFF_HEADER_SIZE = 36
    private const val OFF_ENDIAN_TAG = 40
    private const val OFF_STRING_IDS_SIZE = 56
    private const val OFF_STRING_IDS_OFF = 60
    private const val OFF_TYPE_IDS_SIZE = 64
    private const val OFF_TYPE_IDS_OFF = 68
    private const val OFF_CLASS_DEFS_SIZE = 96
    private const val OFF_CLASS_DEFS_OFF = 100
    private const val OFF_CONTAINER_SIZE = 112 // v41+: size of the whole container file
    private const val OFF_HEADER_OFFSET = 116 // v41+: where this logical DEX's header starts

    /**
     * @param matches called with the raw descriptor bytes (`buf[start until start + length]`);
     * only descriptors for which it returns true are decoded into Strings.
     */
    fun read(dex: ByteArray, matches: (ByteArray, Int, Int) -> Boolean): DexTypes {
        if (dex.size < HEADER_SIZE) throw DexFormatException("file too small to be a DEX file")
        if (dex[0] != 'd'.code.toByte() || dex[1] != 'e'.code.toByte() ||
            dex[2] != 'x'.code.toByte() || dex[3] != '\n'.code.toByte()
        ) {
            throw DexFormatException("bad DEX magic")
        }

        val version = parseVersion(dex)

        val buf = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.getInt(OFF_ENDIAN_TAG) != ENDIAN_CONSTANT) throw DexFormatException("unsupported byte order")
        if (u32(buf, OFF_HEADER_SIZE) < HEADER_SIZE) throw DexFormatException("bad header size")
        if (version >= CONTAINER_VERSION) checkSingleLogicalDex(buf, dex.size)

        val stringIdsSize = u32(buf, OFF_STRING_IDS_SIZE)
        val stringIdsOff = u32(buf, OFF_STRING_IDS_OFF)
        val typeIdsSize = u32(buf, OFF_TYPE_IDS_SIZE)
        val typeIdsOff = u32(buf, OFF_TYPE_IDS_OFF)
        val classDefsSize = u32(buf, OFF_CLASS_DEFS_SIZE)
        val classDefsOff = u32(buf, OFF_CLASS_DEFS_OFF)

        checkTable("string_ids", stringIdsSize, stringIdsOff, 4, dex.size)
        checkTable("type_ids", typeIdsSize, typeIdsOff, 4, dex.size)
        checkTable("class_defs", classDefsSize, classDefsOff, CLASS_DEF_SIZE, dex.size)

        val typeCount = typeIdsSize.toInt()
        val isDefined = BooleanArray(typeCount)
        for (i in 0 until classDefsSize.toInt()) {
            // The first field of a class_def_item is class_idx (an index into type_ids).
            val classIdx = u32(buf, (classDefsOff + i * CLASS_DEF_SIZE).toInt())
            if (classIdx >= typeCount) throw DexFormatException("class definition refers to a missing type")
            isDefined[classIdx.toInt()] = true
        }

        val defined = ArrayList<String>()
        val referencedOnly = ArrayList<String>()
        for (t in 0 until typeCount) {
            val stringIdx = u32(buf, (typeIdsOff + t * 4L).toInt())
            if (stringIdx >= stringIdsSize) throw DexFormatException("type refers to a missing string")
            val dataOff = u32(buf, (stringIdsOff + stringIdx * 4L).toInt())
            if (dataOff >= dex.size) throw DexFormatException("string data offset out of range")

            // string_data_item: uleb128 utf16 length, then NUL-terminated MUTF-8 bytes.
            var p = dataOff.toInt()
            var lebBytes = 0
            while (true) {
                if (p >= dex.size) throw DexFormatException("truncated string length")
                val b = dex[p++].toInt()
                if (++lebBytes > 5) throw DexFormatException("bad string length encoding")
                if (b and 0x80 == 0) break
            }
            val start = p
            var end = start
            while (end < dex.size && dex[end] != 0.toByte()) end++
            if (end >= dex.size) throw DexFormatException("unterminated string")

            val length = end - start
            if (length == 0 || !matches(dex, start, length)) continue

            // DEX strings are MUTF-8, not UTF-8. We decode as UTF-8 because the descriptors we
            // keep (they must match ASCII catalog prefixes) are ASCII, where the two are identical.
            // Do NOT reuse this for arbitrary strings without switching to a real MUTF-8 decoder.
            // The scan for the end of the string (first 0x00 byte) is safe in MUTF-8, which never
            // writes a raw NUL.
            val descriptor = String(dex, start, length, Charsets.UTF_8)
            if (isDefined[t]) defined += descriptor else referencedOnly += descriptor
        }
        return DexTypes(defined, referencedOnly)
    }

    /** Reads the three version digits after the magic ("dex\\n035\\0"). */
    private fun parseVersion(dex: ByteArray): Int {
        var v = 0
        for (i in 4..6) {
            val d = dex[i] - '0'.code.toByte()
            if (d !in 0..9) throw DexFormatException("bad DEX version")
            v = v * 10 + d
        }
        if (dex[7] != 0.toByte()) throw DexFormatException("bad DEX version")
        if (v < MIN_VERSION || v > MAX_VERSION) throw DexFormatException("unsupported DEX version $v")
        return v
    }

    /**
     * A v41 container may hold several logical DEX files. Table offsets are relative to the whole
     * file, so the first logical DEX reads correctly, but the others would be missed silently.
     * Refuse such files, so the scan is reported as partial instead of looking complete.
     */
    private fun checkSingleLogicalDex(buf: ByteBuffer, size: Int) {
        if (size < CONTAINER_HEADER_SIZE || u32(buf, OFF_HEADER_SIZE) < CONTAINER_HEADER_SIZE) {
            throw DexFormatException("truncated DEX container header")
        }
        if (u32(buf, OFF_HEADER_OFFSET) != 0L || u32(buf, OFF_CONTAINER_SIZE) > u32(buf, OFF_FILE_SIZE)) {
            throw DexFormatException("DEX container with several logical DEX files is not supported")
        }
    }

    private fun u32(buf: ByteBuffer, offset: Int): Long = buf.getInt(offset).toLong() and 0xFFFFFFFFL

    private fun checkTable(name: String, count: Long, offset: Long, entrySize: Long, fileSize: Int) {
        if (count == 0L) return
        if (offset < HEADER_SIZE || offset + count * entrySize > fileSize) {
            throw DexFormatException("$name table is outside the file")
        }
    }
}
