package ludo.core.dice

import java.security.MessageDigest

/**
 * The arithmetic of a roll made by two phones. The roller fixes its half by
 * publishing a hash of it, the witness then adds its own half in the open, and
 * only then does the roller open the first. Neither could know the other's
 * half when it chose its own, so neither chose the number.
 *
 * Halves and hashes travel as lower-case hex.
 */
object FairDice {
    const val HALF_BYTES = 32

    fun commitTo(secret: String): String = hex(sha256(bytes(secret)))

    fun opens(commit: String, secret: String): Boolean = isHalf(secret) && commitTo(secret) == commit

    /** The roll, 1 to 6. The bias from taking 64 bits mod 6 is under one part in 10^18. */
    fun die(secret: String, nonce: String, matchId: Long, roll: Int): Int {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(bytes(secret))
        digest.update(bytes(nonce))
        digest.update(ByteArray(8) { (matchId ushr (56 - 8 * it)).toByte() })
        digest.update(ByteArray(4) { (roll ushr (24 - 8 * it)).toByte() })
        val out = digest.digest()
        var n = 0L
        for (i in 0 until 8) n = (n shl 8) or (out[i].toLong() and 0xff)
        return 1 + java.lang.Long.remainderUnsigned(n, 6L).toInt()
    }

    /** True for exactly 32 bytes of lower-case hex, which is what every half and hash is. */
    fun isHalf(text: String): Boolean =
        text.length == HALF_BYTES * 2 && text.all { it in '0'..'9' || it in 'a'..'f' }

    fun hex(b: ByteArray): String {
        val out = StringBuilder(b.size * 2)
        for (x in b) {
            out.append(DIGITS[(x.toInt() ushr 4) and 0xf])
            out.append(DIGITS[x.toInt() and 0xf])
        }
        return out.toString()
    }

    private fun bytes(hex: String): ByteArray =
        ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun sha256(b: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(b)

    private const val DIGITS = "0123456789abcdef"
}
