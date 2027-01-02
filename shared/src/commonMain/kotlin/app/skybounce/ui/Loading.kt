package app.skybounce.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment
import skybounce.shared.generated.resources.Res
import skybounce.shared.generated.resources.allDrawableResources
import app.skybounce.platform.safeArea
import app.skybounce.render.PAINTINGS
import app.skybounce.render.Unpacked

/**
 * Downloads every picture before the game is shown, where pictures are downloaded at all (the web:
 * see [app.skybounce.platform.artDownloads]). Without this the game starts at once and its pictures
 * appear one by one as they arrive; one that fails to arrive is never asked for again and stays
 * blank. Here each file is fetched up to [TRIES] times, and what still fails is kept for [run] to
 * try again. A fetched file is kept by the browser, so the game's own loading finds it at once.
 */
class ArtDownload(private val files: List<DrawableResource> = Res.allDrawableResources.values.toList()) {
    private val left = files.toMutableList()

    /** The files that have arrived, in the order they did. */
    val arrived = mutableStateListOf<DrawableResource>()
    val done: Int get() = arrived.size
    val total: Int get() = files.size
    /** Some files did not arrive after every try; [run] again to ask for them. */
    var failed by mutableStateOf(false)
        private set
    var finished by mutableStateOf(files.isEmpty())
        private set

    suspend fun run() {
        failed = false
        val env = getSystemResourceEnvironment()
        val queue = ArrayDeque(left)
        coroutineScope {
            repeat(WORKERS) {
                launch {
                    while (true) {
                        val file = queue.removeFirstOrNull() ?: break
                        // (unpacked at the same time, beside the game, if the browser can do that; if not, when it is first drawn)
                        if (fetch { if (file in PAINTINGS || !Unpacked.add(file)) getDrawableResourceBytes(env, file) }) { left -= file; arrived += file }
                    }
                }
            }
        }
        if (left.isEmpty()) finished = true else failed = true
    }

    private suspend fun fetch(read: suspend () -> Unit): Boolean {
        repeat(TRIES) { i ->
            try {
                read()
                return true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                delay(RETRY_MS * (i + 1))
            }
        }
        return false
    }

    companion object {
        /**
         * Files asked for side by side. The files are small, so on a connection that answers slowly most of the
         * time goes in waiting for each answer: asking for many at once is what keeps the line busy.
         */
        const val WORKERS = 48
        const val TRIES = 4
        const val RETRY_MS = 700L
    }
}

private val LoadingSky = Brush.verticalGradient(listOf(Color(0xFFBFE3F2), Color(0xFFE6F1DC), Color(0xFFFBE7C2)))
private val BarFill = Brush.horizontalGradient(listOf(Color(0xFF3FAE86), Color(0xFF23664F)))

/** The screen shown while pictures download: the title, a progress bar and, on failure, a retry button. */
@Composable
fun LoadingScreen(fraction: Float, failed: Boolean, onRetry: () -> Unit) {
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(250))
    Box(Modifier.fillMaxSize().background(LoadingSky).windowInsetsPadding(safeArea()), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, modifier = Modifier.padding(24.dp)) {
            SkyTitle("SKY BOUNCE", 50.sp, spacing = 1.sp)
            Heading("An endless climb", 15.sp, color = Ink.copy(alpha = 0.7f))
            Spacer(Modifier.height(36.dp))
            Box(Modifier.width(240.dp).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0x3323392F))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(shown).clip(RoundedCornerShape(5.dp)).background(BarFill))
            }
            Spacer(Modifier.height(14.dp))
            if (failed) {
                Text(
                    "Some of the pictures did not arrive.\nCheck your connection and try again.",
                    color = Ink, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 20.sp,
                )
                Spacer(Modifier.height(16.dp))
                BigButton("Try again", Modifier.width(200.dp), onClick = onRetry)
            } else {
                Text("Loading the sky, ${(shown * 100).toInt()}%", color = Muted, fontSize = 13.sp)
            }
        }
    }
}
