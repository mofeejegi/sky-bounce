package app.skybounce.game

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.floor

/**
 * Presentation data for things the core only knows by index: keepsake names, world descriptions,
 * and the colours of scarves and jackets (the shop's names and prices are in core, see Shop).
 */
object Catalog {
    class Keepsake(val name: String, val note: String)

    /** One per zone, in zone-id order (the order of Worlds.all's zones, flattened). */
    val keepsakes = listOf(
        Keepsake("Paper kite", "Somebody let go of the string a long time ago."),
        Keepsake("Birdhouse", "Still warm. The birds moved higher."),
        Keepsake("Paper lantern", "It was lit for a festival and never came down."),
        Keepsake("Brass spyglass", "For finding the next trampoline before you need it."),
        Keepsake("Aurora globe", "Shake it and the lights move."),
        Keepsake("Tin satellite", "The first one up there. It still says beep."),
        Keepsake("Tin rocket", "A toy that got further than its owner expected."),
        Keepsake("Music box", "It plays the tune the stars hum."),
        Keepsake("Moon rock", "It glows a little when nobody is looking."),
        Keepsake("Wind-up rover", "Six wheels, one key, no hurry."),
        Keepsake("Old radio", "It only picks up one station, very far away."),
        Keepsake("Red sand hourglass", "It runs a little slower here than at home."),
        Keepsake("Paper pinwheel", "Still, still, still, and then all at once."),
        Keepsake("Blue sunset", "On Mars the evening comes in blue."),
        Keepsake("Weather vane", "It has never once pointed the same way twice."),
        Keepsake("Bottled storm", "Keep the cork in."),
        Keepsake("Copper key", "Warm to the touch after every flash."),
        Keepsake("Mittens", "Knitted for hands a bit smaller than yours."),
        Keepsake("Ice flower", "It has not melted yet. It may never."),
        Keepsake("Pocket compass", "North is wherever you are climbing."),
    )

    class World(val title: String, val rule: String, val unlock: String)

    val worlds = listOf(
        World("Earth", "The sky you know: four zones, from the Lowlands to the Wild Blue.", ""),
        World("Space", "From the aurora to the Moon. Less gravity, so every bounce carries higher.", "Climb 8,000 m on Earth, all your runs together"),
        World("The Moon", "Low gravity and no air. Long, floaty bounces that carry higher.", "Climb 8,000 m in Space, all your runs together"),
        World("Mars", "Lighter than Earth. The thin air is still, then gusts.", "Climb 6,000 m on the Moon, all your runs together"),
        World("Jupiter", "Heavy: quick, snappy bounces. Gusting crosswind, and the mats drift.", "Climb 6,000 m on Mars, all your runs together"),
        World("Europa", "Jupiter's ice moon. Low gravity; mats slide when you land and you keep your speed.", "Climb 6,000 m on Jupiter, all your runs together"),
    )

    /** A scarf's ribbon colours ([front] and [back] tails, a [light] fold line) and the tint for the cowl at her neck. */
    class Scarf(val front: Color, val back: Color, val light: Color) {
        val tint: Color = lerp(front, Color.White, 0.18f)
    }

    val scarves = listOf(
        Scarf(Color(0xFFEC9A36), Color(0xFFCF7C2A), Color(0xFFFFC978)), // Amber: the painted original
        Scarf(Color(0xFFD8433F), Color(0xFFB23234), Color(0xFFFF8A7A)), // Crimson
        Scarf(Color(0xFF2FA7B4), Color(0xFF23808C), Color(0xFF8FE3EA)), // Lagoon
        Scarf(Color(0xFF8C6FE0), Color(0xFF6B52BE), Color(0xFFC6B4FF)), // Violet
        Scarf(Color(0xFFF4F1E8), Color(0xFFD6D2C6), Color(0xFFFFFFFF)), // Snow
        Scarf(Color(0xFFF08FA8), Color(0xFFCF6E88), Color(0xFFFFC9D6)), // Rose
        Scarf(Color(0xFF34406E), Color(0xFF252E52), Color(0xFF7E8CC8)), // Midnight
        Scarf(Color(0xFFFFB13B), Color(0xFFF0608A), Color(0xFFFFE08A)), // Sunrise: one gold tail, one pink
    )

    /** Jacket tints, multiplied over the grey jacket mask. Index 0 is the painted original (no tint). */
    val jackets = listOf(
        Color(0xFF5E8A72), Color(0xFFB8404A), Color(0xFF7E4A92), Color(0xFFD9A63A), Color(0xFF3A4470), Color(0xFFEDE9DF),
    )

    /** 1.2000001 -> "1.2". */
    fun multiplier(m: Double): String {
        val tenths = floor(m * 10 + 0.5).toInt()
        return "${tenths / 10}.${tenths % 10}"
    }
}
