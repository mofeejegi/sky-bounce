package app.skybounce.render

// Made by art/her.mjs: do not change by hand.

/** Where a piece of her is on her sheets: its left and top, how wide and high, and its joint in it, in pixels of a sheet as painted. */
internal class HerPiece(val x: Int, val y: Int, val w: Int, val h: Int, val jointX: Float, val jointY: Float)

internal object HerSheet {
    /** Pixels to a world unit, and how wide the sheets are. */
    const val PX = 10f
    const val WIDTH = 960
    val HEAD_CALM = HerPiece(640, 16, 176, 176, 96f, 160f)
    val HEAD_JOY = HerPiece(16, 288, 176, 176, 96f, 160f)
    val HEAD_WORRIED = HerPiece(208, 288, 176, 176, 96f, 160f)
    val HEAD_GRIT = HerPiece(400, 288, 176, 176, 96f, 160f)
    val HEAD_FRONT = HerPiece(592, 288, 160, 176, 80f, 160f)
    val TORSO = HerPiece(16, 16, 176, 256, 96f, 192f)
    val TORSO_INSIDE = HerPiece(608, 480, 160, 64, 80f, 16f)
    val TORSO_FRONT = HerPiece(208, 16, 192, 256, 96f, 192f)
    val TORSO_FRONT_INSIDE = HerPiece(784, 480, 160, 64, 80f, 16f)
    val UPPERARM = HerPiece(768, 288, 64, 176, 32f, 32f)
    val FOREARM = HerPiece(848, 288, 64, 144, 32f, 16f)
    val HAND = HerPiece(128, 480, 64, 96, 32f, 29f)
    val THIGH = HerPiece(528, 16, 96, 240, 48f, 32f)
    val SHIN = HerPiece(416, 16, 96, 256, 48f, 32f)
    val FOOT = HerPiece(16, 480, 96, 112, 32f, 29f)
    val HAND_OPEN = HerPiece(208, 480, 96, 96, 48f, 16f)
    val HAND_FIST = HerPiece(528, 480, 64, 80, 32f, 16f)
    val PALM = HerPiece(320, 480, 80, 96, 32f, 16f)
    val PALM_OPEN = HerPiece(416, 480, 96, 96, 48f, 16f)
    val TORSO_JACKET = HerPiece(16, 16, 160, 240, 80f, 192f)
    val TORSO_SCARF = HerPiece(544, 16, 112, 80, 64f, 192f)
    val TORSO_FRONT_JACKET = HerPiece(192, 16, 176, 240, 96f, 192f)
    val TORSO_FRONT_SCARF = HerPiece(672, 16, 128, 80, 64f, 192f)
    val UPPERARM_JACKET = HerPiece(384, 16, 64, 176, 32f, 32f)
    val FOREARM_JACKET = HerPiece(464, 16, 64, 96, 32f, 16f)
}
