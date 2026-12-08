package com.roc.iptv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Line icons of the app (white, drawn on the orbs). */
object Ico {
    private fun v(d: String, w: Float = 1.8f, fill: Boolean = false) = ImageVector.Builder(
        defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = addPathNodes(d),
        fill = if (fill) SolidColor(Color.White) else null,
        stroke = if (fill) null else SolidColor(Color.White),
        strokeLineWidth = w, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

    val tv = v("M5.5 7h13a2.5 2.5 0 0 1 2.5 2.5v7a2.5 2.5 0 0 1 -2.5 2.5h-13a2.5 2.5 0 0 1 -2.5 -2.5v-7a2.5 2.5 0 0 1 2.5 -2.5z M8 3l4 4 4 -4 M7 21h1 M16 21h1", 2.1f)
    val film = v("M5 10h14a2 2 0 0 1 2 2v7a2 2 0 0 1 -2 2h-14a2 2 0 0 1 -2 -2v-7a2 2 0 0 1 2 -2z M3.5 9.5l16 -4.2 -0.9 -3.2 -16 4.2z M7 5.4l2.2 3.1 M12 4.1l2.2 3.1", 2.1f)
    val reel = v("M2 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0 M9.4 7.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0 M9.4 16.5a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0 M4.9 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0 M13.9 12a1.6 1.6 0 1 0 3.2 0a1.6 1.6 0 1 0 -3.2 0 M20 12v9", 2.1f)
    val replay = v("M4 12a8 8 0 1 0 2.5 -5.8 M4 3v5h5", 2.2f)
    val heart = v("M12 21c0 0 -7 -4.5 -9.5 -9a5.5 5.5 0 0 1 9.5 -6a5.5 5.5 0 0 1 9.5 6c-2.5 4.5 -9.5 9 -9.5 9z", 2f)
    val list = v("M6 3h12a2 2 0 0 1 2 2v14a2 2 0 0 1 -2 2h-12a2 2 0 0 1 -2 -2v-14a2 2 0 0 1 2 -2z M8 8h8 M8 12h8 M8 16h5", 2f)
    val gear = v("M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0 M12 2v3 M12 19v3 M4.2 4.2l2.1 2.1 M17.7 17.7l2.1 2.1 M2 12h3 M19 12h3 M4.2 19.8l2.1 -2.1 M17.7 6.3l2.1 -2.1", 2f)
    val user = v("M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0 M4 21c1.5 -4 4.5 -6 8 -6c3.5 0 6.5 2 8 6", 2f)
    val refresh = v("M20 11a8 8 0 0 0 -14.5 -4.5l-2.5 2.5 M3 4v5h5 M4 13a8 8 0 0 0 14.5 4.5l2.5 -2.5 M21 20v-5h-5", 2f)
    val search = v("M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0 M20 20l-3.5 -3.5", 2f)
    val play = v("M7 4v16l13 -8z", fill = true)
    val back = v("M15 5l-7 7 7 7", 2.2f)
}

/** Background of every screen: night blue to purple and plum, soft light beams, stars and a wave of light. */
@Composable
fun RocBackground(content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0618))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            drawRect(Brush.linearGradient(listOf(Color(0xFF120A2A), Color(0xFF1C0E3D), Color(0xFF2A0F45), Color(0xFF120821)), Offset(0f, 0f), Offset(w, h)))
            drawCircle(Brush.radialGradient(listOf(Color(0x8C9646FF), Color.Transparent), Offset(w * .5f, h * 1.15f), w * .55f), w * .55f, Offset(w * .5f, h * 1.15f))
            drawCircle(Brush.radialGradient(listOf(Color(0x59FF46AA), Color.Transparent), Offset(w * 1.05f, -h * .1f), w * .45f), w * .45f, Offset(w * 1.05f, -h * .1f))
            drawCircle(Brush.radialGradient(listOf(Color(0x59285AFF), Color.Transparent), Offset(-w * .1f, 0f), w * .45f), w * .45f, Offset(-w * .1f, 0f))
            // diagonal light beams
            listOf(Triple(.14f, .2f, Color(0x38A05AFF)), Triple(.42f, .12f, Color(0x28FF50B4)), Triple(.7f, .2f, Color(0x2E3C8CFF))).forEach { (x, bw, c) ->
                rotate(38f, Offset(w * x, h * .5f)) {
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, c, Color.Transparent), w * x - w * bw / 2, w * x + w * bw / 2),
                        Offset(w * x - w * bw / 2, -h), Size(w * bw, h * 3))
                }
            }
            // stars
            listOf(.12f to .18f, .28f to .72f, .66f to .22f, .84f to .64f, .44f to .4f, .92f to .12f, .06f to .58f, .56f to .86f, .76f to .38f, .34f to .1f).forEach { (x, y) ->
                drawCircle(Color(0x99FFFFFF), 1.3.dp.toPx(), Offset(w * x, h * y))
            }
            // wave of light
            val wave = Brush.horizontalGradient(listOf(Color(0x0022E1FF), Color(0x8C7A5CFF), Color(0x73FF4FB8), Color(0x00FFB547)))
            listOf(0f to 2.5f, 22f to 1.4f, 44f to .9f).forEach { (dy, sw) ->
                val y0 = h * .82f + dy.dp.toPx()
                val p = Path().apply {
                    moveTo(-w * .1f, y0)
                    cubicTo(w * .2f, y0 - h * .12f, w * .45f, y0 + h * .1f, w * .55f, y0 - h * .02f)
                    cubicTo(w * .7f, y0 - h * .12f, w * .9f, y0 - h * .08f, w * 1.1f, y0 + h * .02f)
                }
                drawPath(p, wave, style = Stroke(sw.dp.toPx()))
            }
        }
        content()
    }
}

/** see-through glass panel */
fun Modifier.glass(shape: Shape = RoundedCornerShape(18.dp), focused: Boolean = false) =
    this.clip(shape).background(if (focused) Color(0x33FFFFFF) else Color(0x14FFFFFF))
        .border(if (focused) 2.dp else 1.dp, if (focused) Color.White else Color(0x24FFFFFF), shape)

/**
 * A round button like IBO's: a soft matte ball (light from the top-left, no shine spot),
 * grey when idle; purple with a thin ring around it when the remote is on it (or when [accent]).
 */
@Composable
fun Orb(size: Dp, icon: ImageVector, focused: Boolean, accent: Boolean = false, iconSize: Dp = size * 0.46f) {
    val lit = focused || accent
    val sc by animateFloatAsState(if (focused) 1.08f else 1f, label = "orb")
    Box(Modifier.size(size).scale(sc).drawBehind {
        val r = this.size.minDimension / 2
        val c = center
        // soft shadow under the ball
        drawCircle(Brush.radialGradient(listOf(Color(0x66000000), Color.Transparent), Offset(c.x, c.y + r * .12f), r * 1.18f), r * 1.18f, Offset(c.x, c.y + r * .12f))
        if (focused) drawCircle(Brush.radialGradient(listOf(Color(0x809A5CFF), Color.Transparent), c, r * 1.6f), r * 1.6f, c)
        drawCircle(
            Brush.radialGradient(
                if (lit) listOf(Color(0xFFB08BFF), Color(0xFF7C45F0), Color(0xFF5420C4), Color(0xFF3B1292))
                else listOf(Color(0xFF8A8799), Color(0xFF55526A), Color(0xFF34314A), Color(0xFF221F33)),
                Offset(c.x - r * .35f, c.y - r * .4f), r * 1.75f,
            ), r, c,
        )
        // thin ring a little away from the ball, like the focus ring of IBO
        if (focused) drawCircle(Color(0xCCB48CFF), r + 7.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
    }, contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(iconSize), tint = Color.White)
    }
}

/** big round button of the home page with its name under it */
@Composable
fun BigOrb(label: String, icon: ImageVector, modifier: Modifier = Modifier, sub: String = "", onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Column(
        modifier.onFocusChanged { f = it.isFocused }.clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Orb(118.dp, icon, f, iconSize = 52.dp)
        Spacer(Modifier.height(if (f) 22.dp else 16.dp))
        Text(label, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            style = TextStyle(shadow = Shadow(if (f) Color(0xE6AA78FF) else Color(0x80000000), blurRadius = if (f) 18f else 8f)))
        Spacer(Modifier.height(3.dp))
        Text(sub.ifBlank { " " }, color = Color(0xB3FFFFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

/** small rounded-square button (profile, refresh, search), like IBO's top-right ones */
@Composable
fun SmallOrb(icon: ImageVector, modifier: Modifier = Modifier, accent: Boolean = false, size: Dp = 44.dp, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier.size(size).scale(if (f) 1.08f else 1f).onFocusChanged { f = it.isFocused }.clip(shape)
            .background(if (f || accent) Brush.linearGradient(listOf(Color(0xFF9A6BFF), Color(0xFF5A22D6))) else Brush.linearGradient(listOf(Color(0xFF3A3650), Color(0xFF24213A))))
            .border(if (f) 2.dp else 1.dp, if (f) Color.White else Color(0x26FFFFFF), shape)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(size * 0.46f), tint = Color.White) }
}

/** glass pill with a purple 3D ball at the start (Favourites, Change subscription, Settings) */
@Composable
fun OrbPill(text: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Row(
        modifier.onFocusChanged { f = it.isFocused }.glass(RoundedCornerShape(30.dp), f)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Orb(38.dp, icon, false, accent = true, iconSize = 17.dp)
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** set to false only when the screens are drawn as pictures on the build machine */
object Ticker { @JvmField var on = true }

/** clock that moves by itself */
@Composable
fun rememberNow(): Long {
    val t by produceState(System.currentTimeMillis()) {
        while (Ticker.on) { value = System.currentTimeMillis(); delay(15_000) }
    }
    return t
}

object Dates {
    private val sqMonths = listOf("Janar", "Shkurt", "Mars", "Prill", "Maj", "Qershor", "Korrik", "Gusht", "Shtator", "Tetor", "Nëntor", "Dhjetor")
    private val sqDays = listOf("E diel", "E hënë", "E martë", "E mërkurë", "E enjte", "E premte", "E shtunë")
    fun time(t: Long): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))
    fun day(t: Long): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = t }
        return if (Locale.getDefault().language == "sq")
            sqDays[c.get(java.util.Calendar.DAY_OF_WEEK) - 1] + ", " + c.get(java.util.Calendar.DAY_OF_MONTH) + " " + sqMonths[c.get(java.util.Calendar.MONTH)] + " " + c.get(java.util.Calendar.YEAR)
        else SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date(t)).replaceFirstChar { it.uppercase() }
    }
    fun greeting(t: Long): String {
        val h = java.util.Calendar.getInstance().apply { timeInMillis = t }.get(java.util.Calendar.HOUR_OF_DAY)
        return when { h < 12 -> L["morning"]; h < 18 -> L["day"]; else -> L["evening"] }
    }
    /** days until the expiry text given by the server, or null if it is not a date */
    fun daysLeft(exp: String): Long? {
        val s = exp.trim()
        if (s.isBlank()) return null
        val fmts = listOf("dd.MM.yyyy", "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd", "MMMM d, yyyy, h:mm a", "MMMM d, yyyy", "dd/MM/yyyy")
        for (f in fmts) {
            val d = runCatching { SimpleDateFormat(f, Locale.US).apply { isLenient = false }.parse(s) }.getOrNull() ?: continue
            return ((d.time - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0)
        }
        return null
    }
}


/** QR code drawn in dark squares on a white card */
@Composable
fun QrCode(text: String, size: Dp, modifier: Modifier = Modifier) {
    val m = remember(text) {
        runCatching {
            com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0,
                mapOf(com.google.zxing.EncodeHintType.MARGIN to 0, com.google.zxing.EncodeHintType.ERROR_CORRECTION to com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.M))
        }.getOrNull()
    }
    Box(modifier.size(size).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(size * 0.06f)) {
        if (m != null) Canvas(Modifier.fillMaxSize()) {
            val n = m.width
            val cell = this.size.minDimension / n
            for (y in 0 until n) for (x in 0 until n) if (m.get(x, y))
                drawRect(Color(0xFF140C2C), Offset(x * cell, y * cell), Size(cell + 0.6f, cell + 0.6f))
        }
    }
}
