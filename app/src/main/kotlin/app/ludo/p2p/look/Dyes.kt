package app.ludo.p2p.look

/**
 * Every colour in the app, as plain numbers so that a test can check them.
 *
 * The four players are natural dyes: madder, leaf, turmeric and indigo. They
 * were chosen together so that any two stay apart for people who see colour
 * differently; PaletteTest holds them to it. A dye colour always means a player.
 */
object Dye {
    val base = intArrayOf(0xBE261C, 0x2FA25C, 0xE6AC1B, 0x465ABD)

    /** The same dye taken up twice: for depth, and to set ivory against. */
    val deep = intArrayOf(0x74130F, 0x0F5530, 0x7E5200, 0x222F75)

    /** Watered down, to be read on the dark table. */
    val light = intArrayOf(0xFF9C8A, 0x86DBA8, 0xFFD467, 0xA9B8FF)

    // The table: indigo dyed until it is nearly black.
    const val TABLE = 0x161A38
    const val TABLE_DEEP = 0x0D1026
    const val TABLE_LIFT = 0x272D5C

    // The cloth, unbleached and bleached, and the threads that belong to nobody.
    const val KORA = 0xD9C6A0
    const val BLEACHED = 0xF5EFE0
    const val IVORY = 0xF8F3E7
    const val IRON = 0x4A382C
    const val TWINE = 0x9A8560

    const val BONE = 0xEFE4CB
    const val PIP = 0x2A1C16

    // Words on the cloth, where they may lie in the shade, and bad news there.
    const val SOOT = 0x2A1C16
    const val RUST = 0x7A1F08

    // Words on the table.
    const val QUIET = 0xB4BADB
    const val ALERT = 0xFFB59C
}
