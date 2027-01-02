package app.skybounce.platform

import androidx.compose.ui.graphics.Canvas

/**
 * Draws a strip of triangles: [places] holds the x and y of every point, [colors] the colour of each, and [order] the points
 * the strip goes through. Compose has this too, but also hands over a place in a picture for every point, and in a browser
 * each number handed over takes its time.
 */
expect fun Canvas.strip(places: FloatArray, colors: IntArray, order: ShortArray)
