package io.github.devonhope.nudgeband.protocol

/** Band name rules from docs/ble-protocol.md (Name characteristic, firmware 0.7+). */
object BandName {
    const val MAX_BYTES = 20

    /** A problem with [name], or null if the band will accept it (after trimming). */
    fun problem(name: String): String? {
        val t = name.trim()
        val bytes = t.toByteArray(Charsets.UTF_8).size
        return when {
            t.isEmpty() -> "Type a name"
            bytes > MAX_BYTES -> "Too long: $bytes of $MAX_BYTES bytes"
            t.any { Character.isISOControl(it) } -> "No control characters"
            else -> null
        }
    }

    fun encode(name: String): ByteArray {
        problem(name)?.let { throw IllegalArgumentException(it) }
        return name.trim().toByteArray(Charsets.UTF_8)
    }

    fun decode(b: ByteArray): String = String(b, Charsets.UTF_8)
}
