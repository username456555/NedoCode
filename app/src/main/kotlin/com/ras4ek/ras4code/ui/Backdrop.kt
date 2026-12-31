package com.ras4ek.ras4code.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.ras4ek.ras4code.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** A picture the person chose from the gallery, if it is still on disk. */
fun customWallpaper(prefs: Prefs): String? =
    prefs.wallpaper.takeIf { it.isNotBlank() && File(it).isFile }

/** Which background is active: "custom" for a gallery picture, a built-in kind, or null for none. */
fun activeBackdrop(prefs: Prefs): String? {
    if (customWallpaper(prefs) != null) return "custom"
    return when (prefs.background) {
        "auto" -> when (prefs.theme) {
            "newyear" -> "newyear"
            "neon" -> "neon"
            "signature" -> "aurora"
            "emerald" -> "fireflies"
            else -> null
        }
        "none", "" -> null
        "aurora", "neon", "newyear", "stars", "sunset", "ocean", "sakura", "fireflies" -> prefs.background
        else -> null
    }
}

private class Star(val x: Float, val y: Float, val r: Float, val phase: Float, val speed: Float)
private class Flake(val x: Float, val y0: Float, val speed: Float, val phase: Float, val sway: Float)
private class Bokeh(val x: Float, val y: Float, val r: Float, val phase: Float, val speed: Float, val hue: Int)
private class Speck(val x: Float, val y: Float, val r: Float, val phase: Float, val speed: Float)
private class Streak(val x: Float, val y0: Float, val len: Float, val speed: Float, val alpha: Float)
private class Petal(val x: Float, val y0: Float, val speed: Float, val phase: Float, val size: Float, val spin: Float, val drift: Float, val hue: Int)
private class Cloud(val x: Float, val y: Float, val w: Float, val speed: Float, val alpha: Float)

private val PetalColors = listOf(Color(0xFFFFC2D6), Color(0xFFFF9EBB), Color(0xFFFFDCE8), Color(0xFFF8A5C2))
private val BokehColors = listOf(Color(0xFFFFD166), Color(0xFFFF8FA3), Color(0xFF7CFFCB), Color(0xFF8AB4FF), Color(0xFFC4B5FD))

private class BackdropData(seed: String) {
    private val rnd = Random(seed.hashCode() * 31 + 17)
    val stars: List<Star> = List(72) {
        Star(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat() * 1.25f + 0.45f, rnd.nextFloat() * 6.28f, rnd.nextFloat() * 1.7f + 0.4f)
    }
    val snow: List<Flake> = List(42) {
        Flake(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat() * 0.032f + 0.025f, rnd.nextFloat() * 6.28f, rnd.nextFloat())
    }
    val bokeh: List<Bokeh> = List(10) {
        Bokeh(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat() * 0.07f + 0.04f, rnd.nextFloat() * 6.28f, rnd.nextFloat() * 0.8f + 0.3f, rnd.nextInt(5))
    }
    val specks: List<Speck> = List(24) {
        Speck(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat() * 0.0045f + 0.0028f, rnd.nextFloat() * 6.28f, rnd.nextFloat() * 0.9f + 0.3f)
    }
    val rain: List<Streak> = List(34) {
        Streak(rnd.nextFloat() * 1.18f, rnd.nextFloat() * 1.15f, rnd.nextFloat() * 0.055f + 0.035f, rnd.nextFloat() * 0.8f + 0.65f, rnd.nextFloat() * 0.16f + 0.10f)
    }
    val petals: List<Petal> = List(22) {
        Petal(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat() * 0.028f + 0.018f, rnd.nextFloat() * 6.28f,
            rnd.nextFloat() * 0.015f + 0.011f, (rnd.nextFloat() - 0.5f) * 140f, (rnd.nextFloat() - 0.5f) * 0.028f, rnd.nextInt(4))
    }
    val clouds: List<Cloud> = List(8) {
        Cloud(rnd.nextFloat(), 0.10f + rnd.nextFloat() * 0.44f, rnd.nextFloat() * 0.32f + 0.22f, rnd.nextFloat() * 0.5f + 0.2f, rnd.nextFloat() * 0.14f + 0.10f)
    }
}

/**
 * A small clock that wakes the canvas at a fixed, battery-friendly frame rate and stops when
 * the composable leaves the screen.
 */
@Composable
private fun backdropClock(key: Any?, fps: Int): Float {
    var time by remember(key) { mutableFloatStateOf(0f) }
    LaunchedEffect(key, fps) {
        var prev = withFrameNanos { it }
        var acc = 0f
        val step = 1f / fps
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - prev).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
            prev = now
            acc += dt
            if (acc >= step) {
                time += acc
                acc = 0f
            }
        }
    }
    return time
}

/**
 * Original live backgrounds drawn on the phone with Compose Canvas: no downloaded art,
 * simple shapes, 24 fps. "custom" is not handled here; use [WallpaperBackdrop] for a gallery picture.
 */
@Composable
fun Backdrop(kind: String, dark: Boolean, modifier: Modifier = Modifier) {
    val time = backdropClock(kind, 24)
    val data = remember(kind) { BackdropData(kind) }
    Canvas(modifier.fillMaxSize()) {
        val t = time
        when (kind) {
            "aurora" -> drawAurora(t, dark, data)
            "neon" -> drawNeon(t, dark, data)
            "newyear" -> drawNewYear(t, dark, data)
            "stars" -> drawStarryNight(t, dark, data)
            "sunset" -> drawSunset(t, dark, data)
            "ocean" -> drawOcean(t, dark, data)
            "sakura" -> drawSakura(t, dark, data)
            "fireflies" -> drawForestFireflies(t, dark, data)
        }
    }
}

/**
 * The person's own picture (for example saved from Pinterest) with a slow Ken Burns move
 * and a chosen particle effect on top. Loaded from app files, so it works offline.
 */
@Composable
fun WallpaperBackdrop(path: String, effect: String, dark: Boolean, modifier: Modifier = Modifier) {
    val time = backdropClock(path + effect, 20)
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxSide / (sample * 2) >= 1440) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    val data = remember(path, effect) { BackdropData("wallpaper:$effect:${path.hashCode()}") }
    Canvas(modifier.fillMaxSize()) {
        val t = time
        val image = bitmap
        if (image == null) {
            drawRect(
                Brush.verticalGradient(
                    if (dark) listOf(Color(0xFF0B1020), Color(0xFF1E293B), Color(0xFF0B1020))
                    else listOf(Color(0xFFF8FAFC), Color(0xFFE2E8F0), Color(0xFFF8FAFC))
                )
            )
        } else {
            drawCustomWallpaper(image, t)
            // Soft vignette keeps the chat readable on any picture.
            drawRect(Brush.verticalGradient(listOf(
                Color.Black.copy(alpha = if (dark) 0.20f else 0.03f),
                if (dark) Color.Black.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.10f),
                Color.Black.copy(alpha = if (dark) 0.34f else 0.05f),
            )))
            drawCustomEffect(effect, t, dark, data)
        }
    }
}

private fun DrawScope.drawCustomWallpaper(image: ImageBitmap, t: Float) {
    val canvasAspect = size.width / size.height
    val imageAspect = image.width.toFloat() / image.height.toFloat()
    val fitW: Float
    val fitH: Float
    if (imageAspect > canvasAspect) {
        fitH = image.height.toFloat()
        fitW = fitH * canvasAspect
    } else {
        fitW = image.width.toFloat()
        fitH = fitW / canvasAspect
    }
    val zoom = 1.06f + 0.035f * sin(t * 0.085f)
    val rawW = (fitW / zoom).coerceAtMost(image.width.toFloat())
    val rawH = (fitH / zoom).coerceAtMost(image.height.toFloat())
    val sw = rawW.roundToInt().coerceIn(1, image.width)
    val sh = rawH.roundToInt().coerceIn(1, image.height)
    val spareX = (image.width - sw).coerceAtLeast(0)
    val spareY = (image.height - sh).coerceAtLeast(0)
    val panX = (0.5f + 0.34f * sin(t * 0.055f)).coerceIn(0f, 1f)
    val panY = (0.5f + 0.30f * cos(t * 0.043f)).coerceIn(0f, 1f)
    val sx = (spareX * panX).roundToInt().coerceIn(0, spareX)
    val sy = (spareY * panY).roundToInt().coerceIn(0, spareY)
    drawImage(
        image = image,
        srcOffset = IntOffset(sx, sy),
        srcSize = IntSize(sw, sh),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
        filterQuality = FilterQuality.Low,
    )
}

private fun DrawScope.drawCustomEffect(kind: String, t: Float, dark: Boolean, data: BackdropData) {
    val effect = if (kind == "auto") (if (dark) "sparkles" else "bokeh") else kind
    when (effect) {
        "sparkles" -> drawSparkles(t, dark, data)
        "bokeh" -> drawBokehEffect(t, dark, data, 0.8f)
        "snow" -> drawSnowEffect(t, dark, data, 1f)
        "stars" -> drawStarDust(t, dark, data)
        "rain" -> drawRain(t, data)
        "petals" -> drawPetals(t, data, if (dark) 0.95f else 0.8f)
        "fireflies" -> drawFirefliesEffect(t, data, if (dark) 1f else 0.7f)
    }
}

// ---- shared particle effects ----

private fun DrawScope.drawSparkles(t: Float, dark: Boolean, data: BackdropData, amount: Float = 1f) {
    val col = if (dark) Color(0xFFFFF7D6) else Color(0xFFFFF0B8)
    for (s in data.stars) {
        val x = ((s.x + t * 0.0028f * s.speed) % 1f) * size.width
        val y = s.y * size.height
        val tw = 0.5f + 0.5f * sin(t * s.speed * 1.9f + s.phase)
        val a = ((0.12f + 0.80f * tw) * amount * (if (dark) 1f else 0.75f)).coerceIn(0f, 1f)
        val r = s.r * size.width * 0.0016f
        drawCircle(col.copy(alpha = a), r, Offset(x, y))
        if (s.r > 1.5f) {
            val arm = r * 4.2f
            val lineA = (a * 0.55f).coerceIn(0f, 0.7f)
            drawLine(col.copy(alpha = lineA), Offset(x - arm, y), Offset(x + arm, y), strokeWidth = 1.3f, cap = StrokeCap.Round)
            drawLine(col.copy(alpha = lineA), Offset(x, y - arm), Offset(x, y + arm), strokeWidth = 1.3f, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawBokehEffect(t: Float, dark: Boolean, data: BackdropData, amount: Float = 1f) {
    for (b in data.bokeh) {
        val x = (((b.x + 0.04f * sin(t * b.speed + b.phase)) % 1f) + 1f) % 1f * size.width
        val y = (((b.y - t * 0.006f * b.speed) % 1f) + 1f) % 1f * size.height
        val c = Offset(x, y)
        val col = BokehColors[b.hue % BokehColors.size]
        val a = (0.11f + 0.10f * (0.5f + 0.5f * sin(t * 0.6f + b.phase))) * amount * if (dark) 1.25f else 0.9f
        val r = b.r * size.minDimension
        drawCircle(
            Brush.radialGradient(
                listOf(col.copy(alpha = (a * 1.8f).coerceAtMost(0.55f)), col.copy(alpha = a * 0.6f), Color.Transparent),
                center = c, radius = r,
            ),
            r, c,
        )
    }
}

private fun DrawScope.drawSnowEffect(t: Float, dark: Boolean, data: BackdropData, amount: Float = 1f) {
    for (s in data.snow) {
        val y = ((s.y0 + t * s.speed) % 1f) * size.height
        val rawX = s.x * size.width + sin(t * 0.7f + s.phase) * s.sway * size.width * 0.04f
        val x = ((rawX % size.width) + size.width) % size.width
        val radius = size.width * (0.0014f + s.sway * 0.0018f)
        val alpha = (if (dark) 0.85f else 0.52f) * (0.55f + 0.45f * s.sway) * amount
        val col = if (dark) Color.White.copy(alpha = alpha) else Color(0xFF4C6EF5).copy(alpha = alpha)
        drawCircle(col, radius, Offset(x, y))
    }
}

private fun DrawScope.drawRain(t: Float, data: BackdropData) {
    for (s in data.rain) {
        val y = (((s.y0 + t * s.speed * 0.42f) % 1.2f) - 0.1f)
        val x = (((s.x - y * 0.15f) % 1.15f) + 1.15f) % 1.15f - 0.05f
        val start = Offset(x * size.width, y * size.height)
        val end = Offset(start.x + s.len * size.height * 0.15f, start.y + s.len * size.height)
        drawLine(Color(0xFFCFE8FF).copy(alpha = s.alpha), start, end, strokeWidth = 1.5f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawPetals(t: Float, data: BackdropData, amount: Float = 1f) {
    for (p in data.petals) {
        val y = (((p.y0 + t * p.speed) % 1.16f) - 0.08f) * size.height
        val rawX = p.x + t * p.drift + 0.07f * sin(t * 0.55f + p.phase)
        val x = (((rawX % 1f) + 1f) % 1f) * size.width
        val w = p.size * size.minDimension
        val h = w * 0.62f
        val col = PetalColors[p.hue % PetalColors.size]
        val a = ((0.42f + 0.36f * (0.5f + 0.5f * sin(t * 1.1f + p.phase))) * amount).coerceIn(0f, 1f)
        rotate(degrees = t * p.spin + p.phase * 30f, pivot = Offset(x, y)) {
            drawOval(col.copy(alpha = a), topLeft = Offset(x - w / 2f, y - h / 2f), size = Size(w, h))
        }
    }
}

private fun DrawScope.drawFirefliesEffect(t: Float, data: BackdropData, amount: Float = 1f) {
    for (p in data.specks) {
        val x = (((p.x + 0.07f * sin(t * p.speed * 0.55f + p.phase)) % 1f) + 1f) % 1f * size.width
        val y = (((p.y + 0.05f * cos(t * p.speed * 0.43f + p.phase * 1.4f)) % 1f) + 1f) % 1f * size.height
        val pulse = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * p.speed * 1.5f + p.phase))
        val col = Color(0xFFB9FF9E)
        val r = p.r * size.minDimension
        drawCircle(col.copy(alpha = (0.11f * pulse * amount).coerceIn(0f, 0.5f)), r * 4.2f, Offset(x, y))
        drawCircle(col.copy(alpha = (0.90f * pulse * amount).coerceIn(0f, 1f)), r, Offset(x, y))
    }
}

private fun DrawScope.drawStarDust(t: Float, dark: Boolean, data: BackdropData) {
    val starColor = if (dark) Color.White else Color(0xFF1E3A8A)
    for (s in data.stars) {
        val x = ((s.x + t * 0.0018f * s.speed) % 1f) * size.width
        val y = s.y * size.height
        val tw = 0.35f + 0.6f * (0.5f + 0.5f * sin(t * s.speed * 1.7f + s.phase))
        val r = s.r * size.width * 0.0014f
        drawCircle(starColor.copy(alpha = (tw * if (dark) 0.9f else 0.65f).toFloat()), r, Offset(x, y))
        if (s.r > 1.65f) drawCircle(starColor.copy(alpha = (tw * 0.18f).toFloat()), r * 3.2f, Offset(x, y))
    }
    val cycle = 5.4f
    val local = t % cycle
    if (local < 0.85f) {
        val f = local / 0.85f
        val x = size.width * (0.12f + 0.76f * f)
        val y = size.height * (0.10f + 0.30f * f)
        val tail = size.width * 0.17f
        val col = if (dark) Color.White else Color(0xFF1E40AF)
        val a = (1f - f).coerceIn(0f, 1f)
        drawLine(
            Brush.linearGradient(listOf(col.copy(alpha = 0f), col.copy(alpha = a * 0.95f)), start = Offset(x - tail, y - tail * 0.36f), end = Offset(x, y)),
            Offset(x - tail, y - tail * 0.36f), Offset(x, y), strokeWidth = 3f, cap = StrokeCap.Round,
        )
        drawCircle(col.copy(alpha = a * 0.9f), 2.6f, Offset(x, y))
    }
}

// ---- built-in backgrounds ----

private fun DrawScope.drawAurora(t: Float, dark: Boolean, data: BackdropData) {
    val top = if (dark) Color(0xFF040B14) else Color(0xFFF3F8FC)
    val mid = if (dark) Color(0xFF071821) else Color(0xFFEDF7F5)
    drawRect(Brush.verticalGradient(listOf(top, mid, top)))
    if (dark) for (s in data.stars) {
        val a = 0.2f + 0.35f * (0.5f + 0.5f * sin(t * s.speed + s.phase))
        drawCircle(Color.White.copy(alpha = a), s.r * size.width * 0.0012f, Offset(s.x * size.width, s.y * size.height * 0.7f))
    }
    val colors = listOf(Color(0xFF2DD4BF), Color(0xFF8B5CF6), Color(0xFF38BDF8), Color(0xFFF472B6), Color(0xFF34D399))
    val boost = if (dark) 0.24f else 0.18f
    for (i in 0 until 5) {
        val ang = t * (0.07f + i * 0.013f) + i * 1.7f
        val cx = (0.5f + 0.34f * cos(ang + i)) * size.width
        val cy = (0.42f + 0.22f * sin(ang * 1.23f + i * 0.8f)) * size.height
        val r = size.minDimension * (0.54f + 0.10f * sin(t * 0.11f + i))
        drawCircle(
            brush = Brush.radialGradient(
                listOf(colors[i].copy(alpha = boost), colors[i].copy(alpha = boost * 0.42f), Color.Transparent),
                center = Offset(cx, cy), radius = r,
            ),
            radius = r, center = Offset(cx, cy),
        )
    }
    for (band in 0 until 2) {
        val ribbon = Path()
        val yBase = size.height * (if (band == 0) 0.30f else 0.42f)
        for (x in 0..24) {
            val fx = x / 24f
            val y = yBase + sin(fx * 6.2f + t * (0.45f + band * 0.12f) + band) * size.height * (0.05f - band * 0.012f) +
                sin(fx * 12f - t * 0.3f + band * 2f) * size.height * 0.018f
            if (x == 0) ribbon.moveTo(fx * size.width, y) else ribbon.lineTo(fx * size.width, y)
        }
        drawPath(ribbon, color = (if (band == 0) Color(0xFF5EEAD4) else Color(0xFFA78BFA)).copy(alpha = if (dark) 0.14f else 0.16f),
            style = Stroke(width = size.height * (if (band == 0) 0.048f else 0.032f), cap = StrokeCap.Round))
    }
}

private fun DrawScope.drawNeon(t: Float, dark: Boolean, data: BackdropData) {
    val top = if (dark) Color(0xFF12021F) else Color(0xFFF6ECFF)
    val skyBottom = if (dark) Color(0xFF2A0B3D) else Color(0xFFFFD9F2)
    val horizon = size.height * 0.48f
    val floorTop = if (dark) Color(0xFF12041E) else Color(0xFFFBE9FF)
    val floorBottom = if (dark) Color(0xFF06010C) else Color(0xFFFFF7FE)
    drawRect(Brush.verticalGradient(listOf(top, skyBottom), startY = 0f, endY = horizon), size = Size(size.width, horizon))
    drawRect(Brush.verticalGradient(listOf(floorTop, floorBottom), startY = horizon, endY = size.height),
        topLeft = Offset(0f, horizon), size = Size(size.width, size.height - horizon))
    if (dark) for (s in data.stars.take(40)) {
        val a = 0.15f + 0.35f * (0.5f + 0.5f * sin(t * s.speed + s.phase))
        drawCircle(Color.White.copy(alpha = a), s.r * 0.7f, Offset(s.x * size.width, s.y * horizon * 0.78f))
    }
    // Sun with retro stripes.
    val c = Offset(size.width * 0.5f, horizon - size.height * 0.085f)
    val sunR = size.width * 0.24f
    drawCircle(
        Brush.linearGradient(listOf(Color(0xFFFFE066), Color(0xFFFF6B9A), Color(0xFFFF2D95)),
            start = Offset(c.x, c.y - sunR), end = Offset(c.x, c.y + sunR)),
        radius = sunR, center = c,
    )
    val stripe = if (dark) Color(0xFF260A38) else Color(0xFFF3D7F5)
    for (i in 0 until 6) {
        val fy = c.y + sunR * (0.05f + i * 0.17f)
        val hgt = sunR * (0.025f + i * 0.012f)
        drawRect(stripe.copy(alpha = 0.92f), topLeft = Offset(c.x - sunR, fy), size = Size(sunR * 2, hgt))
    }
    drawLine(Color(0xFFFF2D95).copy(alpha = if (dark) 0.85f else 0.6f), Offset(0f, horizon), Offset(size.width, horizon), strokeWidth = 3f)
    // Perspective floor grid.
    val vx = size.width * 0.5f
    val lineColor = if (dark) Color(0xFF00F0FF) else Color(0xFF9D4EDD)
    for (i in -8..8) {
        val bx = vx + i * size.width * 0.19f
        drawLine(lineColor.copy(alpha = 0.30f), Offset(vx + i * size.width * 0.012f, horizon), Offset(bx, size.height), strokeWidth = 1.6f)
    }
    val scroll = (t * 0.4f) % 1f
    for (i in 0 until 13) {
        val f = (i + scroll) / 13f
        val y = horizon + (f * f * 1.05f) * (size.height - horizon)
        val alpha = (0.15f + 0.55f * f).coerceAtMost(0.8f)
        drawLine(Color(0xFFFF3DDA).copy(alpha = alpha), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.2f + f * 2.2f)
    }
    drawCircle(
        Brush.radialGradient(listOf(Color(0xFFFF2D95).copy(alpha = if (dark) 0.22f else 0.16f), Color.Transparent), center = Offset(vx, horizon), radius = size.width * 0.6f),
        radius = size.width * 0.6f, center = Offset(vx, horizon),
    )
}

private fun DrawScope.drawNewYear(t: Float, dark: Boolean, data: BackdropData) {
    val top = if (dark) Color(0xFF050817) else Color(0xFFEAF2FF)
    val mid = if (dark) Color(0xFF0A1230) else Color(0xFFF6FAFF)
    val bottom = if (dark) Color(0xFF040611) else Color(0xFFE8F0FB)
    drawRect(Brush.verticalGradient(listOf(top, mid, bottom)))
    for (s in data.stars) {
        val a = 0.2f + 0.5f * (0.5f + 0.5f * sin(t * s.speed + s.phase))
        val col = if (dark) Color.White.copy(alpha = a) else Color(0xFF3B5BDB).copy(alpha = a * 0.5f)
        drawCircle(col, s.r * size.width * 0.0012f, Offset(s.x * size.width, s.y * size.height * 0.75f))
    }
    drawCircle(Brush.radialGradient(listOf(Color(0xFF2563EB).copy(alpha = if (dark) 0.22f else 0.12f), Color.Transparent), center = Offset(size.width * 0.2f, size.height * 0.75f), radius = size.width * 0.8f), size.width * 0.8f, Offset(size.width * 0.2f, size.height * 0.75f))
    drawCircle(Brush.radialGradient(listOf(Color(0xFF7C3AED).copy(alpha = if (dark) 0.18f else 0.10f), Color.Transparent), center = Offset(size.width * 0.85f, size.height * 0.65f), radius = size.width * 0.7f), size.width * 0.7f, Offset(size.width * 0.85f, size.height * 0.65f))
    drawBokehEffect(t, dark, data, 1f)
    // Fireworks: three bursts on a loop.
    val fwColors = listOf(Color(0xFFFFD166), Color(0xFFFF5C8A), Color(0xFF5EEAD4))
    for (b in 0 until 3) {
        val life = 1.35f
        val age = (t + b * 1.55f) % 4.2f
        if (age < life) {
            val f = age / life
            val cx = size.width * (0.25f + 0.25f * b)
            val cy = size.height * (0.20f + 0.06f * (b % 2))
            val radius = size.width * (0.17f + 0.03f * b) * (1f - (1f - f).pow(2f))
            val alpha = (1f - f).coerceIn(0f, 1f)
            val col = fwColors[b]
            for (i in 0 until 18) {
                val ang = i * (2f * PI.toFloat() / 18f)
                val innerX = cx + cos(ang) * radius * 0.78f
                val innerY = cy + sin(ang) * radius * 0.78f + f * f * size.height * 0.03f
                val px = cx + cos(ang) * radius
                val py = cy + sin(ang) * radius + f * f * size.height * 0.04f
                drawLine(col.copy(alpha = alpha * 0.55f), Offset(innerX, innerY), Offset(px, py), strokeWidth = 2.4f, cap = StrokeCap.Round)
                drawCircle(col.copy(alpha = alpha), 2.6f, Offset(px, py))
            }
            drawCircle(Color.White.copy(alpha = alpha * 0.8f), 2f, Offset(cx, cy))
        }
    }
    // Garland across the top.
    val bulbs = 13
    val baseY = size.height * 0.045f
    val sag = size.height * 0.045f
    val garlandColors = listOf(Color(0xFFFFD166), Color(0xFFFF5C8A), Color(0xFF5EEAD4), Color(0xFF7CFFCB), Color(0xFF8AB4FF))
    val path = Path()
    for (i in 0..60) {
        val f = i / 60f
        val x = size.width * f
        val y = baseY + sin(f * PI.toFloat()) * sag
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color = Color(0xFF94A3B8).copy(alpha = 0.45f), style = Stroke(width = 2.4f))
    for (i in 0 until bulbs) {
        val f = (i + 0.5f) / bulbs
        val x = size.width * f
        val y = baseY + sin(f * PI.toFloat()) * sag + size.height * 0.006f
        val tw = 0.55f + 0.45f * (0.5f + 0.5f * sin(t * 2.1f + i * 1.4f))
        val col = garlandColors[i % garlandColors.size]
        val r = size.width * 0.0105f
        drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.45f * tw), Color.Transparent), center = Offset(x, y), radius = r * 3.2f), r * 3.2f, Offset(x, y))
        drawCircle(col.copy(alpha = 0.95f * tw), r, Offset(x, y))
        drawCircle(Color.White.copy(alpha = 0.55f * tw), r * 0.35f, Offset(x - r * 0.25f, y - r * 0.25f))
    }
    drawSnowEffect(t, dark, data, 1f)
}

private fun DrawScope.drawStarryNight(t: Float, dark: Boolean, data: BackdropData) {
    val top = if (dark) Color(0xFF03050C) else Color(0xFFEFF4FF)
    val mid = if (dark) Color(0xFF0B1026) else Color(0xFFE8EEFF)
    val bottom = if (dark) Color(0xFF050814) else Color(0xFFF7FAFF)
    drawRect(Brush.verticalGradient(listOf(top, mid, bottom)))
    // Soft nebula clouds.
    val glow = if (dark) 0.20f else 0.12f
    drawCircle(Brush.radialGradient(listOf(Color(0xFF6366F1).copy(alpha = glow), Color(0xFF8B5CF6).copy(alpha = glow * 0.45f), Color.Transparent), center = Offset(size.width * 0.7f, size.height * 0.35f), radius = size.width * 0.7f),
        size.width * 0.7f, Offset(size.width * 0.7f, size.height * 0.35f))
    drawCircle(Brush.radialGradient(listOf(Color(0xFF0EA5E9).copy(alpha = glow * 0.8f), Color.Transparent), center = Offset(size.width * 0.2f, size.height * 0.62f), radius = size.width * 0.62f),
        size.width * 0.62f, Offset(size.width * 0.2f, size.height * 0.62f))
    // Diagonal milky way band.
    drawLine(Brush.linearGradient(listOf(Color(0xFF818CF8).copy(alpha = 0f), Color(0xFFC7D2FE).copy(alpha = if (dark) 0.10f else 0.12f), Color(0xFF818CF8).copy(alpha = 0f)),
        start = Offset(0f, size.height * 0.8f), end = Offset(size.width, size.height * 0.15f)),
        Offset(0f, size.height * 0.8f), Offset(size.width, size.height * 0.15f), strokeWidth = size.width * 0.28f)
    drawStarDust(t, dark, data)
}

private fun DrawScope.drawSunset(t: Float, dark: Boolean, data: BackdropData) {
    val top = if (dark) Color(0xFF20123A) else Color(0xFFFFE0C8)
    val mid = if (dark) Color(0xFF6D2E5B) else Color(0xFFFFB199)
    val horizon = if (dark) Color(0xFFB85C6A) else Color(0xFFFFD28A)
    val bottom = if (dark) Color(0xFF241438) else Color(0xFFFFF0DC)
    drawRect(Brush.verticalGradient(listOf(top, mid, horizon, bottom), startY = 0f, endY = size.height))
    val sunX = size.width * (0.5f + 0.05f * sin(t * 0.04f))
    val sunY = size.height * 0.56f
    val sunR = size.width * 0.16f
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF3C4).copy(alpha = 0.55f), Color(0xFFFFD166).copy(alpha = 0.25f), Color.Transparent), center = Offset(sunX, sunY), radius = sunR * 3.4f),
        sunR * 3.4f, Offset(sunX, sunY))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF7D6), Color(0xFFFFC15E)), center = Offset(sunX, sunY - sunR * 0.25f), radius = sunR * 1.4f),
        sunR, Offset(sunX, sunY))
    drawClouds(t, dark, data)
    val waterTop = size.height * 0.74f
    drawRect(Brush.verticalGradient(listOf(if (dark) Color(0xFF3B1F4A).copy(alpha = 0.7f) else Color(0xFFFFD9B0).copy(alpha = 0.55f), if (dark) Color(0xFF110C26) else Color(0xFF8E6C9E).copy(alpha = 0.55f)), startY = waterTop, endY = size.height),
        topLeft = Offset(0f, waterTop), size = Size(size.width, size.height - waterTop))
    // Sun reflection dashes on the water.
    for (i in 0 until 7) {
        val f = i / 6f
        val y = waterTop + f * (size.height - waterTop) * 0.86f + size.height * 0.012f
        val w = size.width * (0.09f + 0.13f * f) * (0.75f + 0.25f * sin(t * 0.8f + i))
        drawLine(Color(0xFFFFE6A8).copy(alpha = (0.55f - f * 0.38f).coerceAtLeast(0.08f)),
            Offset(sunX - w, y), Offset(sunX + w, y), strokeWidth = 2.2f + f * 2f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.drawClouds(t: Float, dark: Boolean, data: BackdropData) {
    val base = if (dark) Color(0xFFFFB7A8) else Color.White
    for (c in data.clouds) {
        val cx = (((c.x + t * c.speed * 0.008f) % 1.35f) + 1.35f) % 1.35f - 0.17f
        val x = cx * size.width
        val y = c.y * size.height
        val w = c.w * size.width
        val h = w * 0.22f
        val col = base.copy(alpha = (c.alpha * if (dark) 0.55f else 0.7f).coerceIn(0f, 1f))
        drawOval(col, topLeft = Offset(x - w * 0.5f, y - h * 0.5f), size = Size(w, h))
        drawOval(col, topLeft = Offset(x - w * 0.32f, y - h * 0.95f), size = Size(w * 0.62f, h * 0.95f))
        drawOval(col.copy(alpha = (col.alpha * 0.75f)), topLeft = Offset(x - w * 0.12f, y - h * 0.82f), size = Size(w * 0.42f, h * 0.8f))
    }
}

private fun DrawScope.drawOcean(t: Float, dark: Boolean, data: BackdropData) {
    val top = if (dark) Color(0xFF021C2E) else Color(0xFFDDF4FF)
    val mid = if (dark) Color(0xFF064663) else Color(0xFF7DD3FC)
    val bottom = if (dark) Color(0xFF01111C) else Color(0xFF0369A1)
    drawRect(Brush.verticalGradient(listOf(top, mid, bottom)))
    val mx = size.width * 0.74f
    val my = size.height * 0.20f
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFBD6).copy(alpha = if (dark) 0.45f else 0.7f), Color.Transparent), center = Offset(mx, my), radius = size.width * 0.44f),
        size.width * 0.44f, Offset(mx, my))
    drawCircle(Color(0xFFFFF7D6).copy(alpha = 0.92f), size.width * 0.075f, Offset(mx, my))
    if (dark) for (s in data.stars.take(38)) {
        val a = 0.15f + 0.4f * (0.5f + 0.5f * sin(t * s.speed + s.phase))
        drawCircle(Color.White.copy(alpha = a), s.r * 0.7f, Offset(s.x * size.width, s.y * size.height * 0.48f))
    }
    // Soft moon rays.
    for (i in 0 until 3) {
        val spread = size.width * (0.10f + i * 0.10f)
        val endX = mx + sin(t * 0.12f + i * 1.4f) * size.width * 0.18f + (i - 1) * size.width * 0.12f
        val ray = Path().apply {
            moveTo(mx, my)
            lineTo(endX - spread, size.height * 0.86f)
            lineTo(endX + spread, size.height * 0.86f)
            close()
        }
        drawPath(ray, color = Color(0xFFD8F3FF).copy(alpha = if (dark) 0.05f else 0.08f))
    }
    // Layered waves.
    for (layer in 0 until 4) {
        val baseY = size.height * (0.55f + layer * 0.10f)
        val amp = size.height * (0.012f + layer * 0.006f)
        val speed = 0.35f + layer * 0.12f
        val path = Path()
        path.moveTo(0f, size.height)
        for (x in 0..36) {
            val fx = x / 36f
            val y = baseY + sin(fx * (6.28f * (1.2f + layer * 0.35f)) + t * speed + layer * 1.3f) * amp +
                sin(fx * 17f - t * 0.4f + layer) * amp * 0.35f
            path.lineTo(fx * size.width, y)
        }
        path.lineTo(size.width, size.height)
        path.close()
        val col = when (layer) {
            0 -> Color(0xFF0E7490)
            1 -> Color(0xFF075985)
            2 -> Color(0xFF0C4A6E)
            else -> Color(0xFF082F49)
        }
        drawPath(path, color = if (dark) col.copy(alpha = 0.62f + layer * 0.09f) else col.copy(alpha = 0.26f + layer * 0.13f))
    }
    // Foam glints on the top wave.
    for (i in 0 until 16) {
        val fx = ((i * 0.137f + t * 0.006f) % 1f)
        val y = size.height * 0.56f + sin(fx * 7.5f + t * 0.35f) * size.height * 0.012f
        drawCircle(Color.White.copy(alpha = 0.26f), 1.6f, Offset(fx * size.width, y))
    }
}

private fun DrawScope.drawSakura(t: Float, dark: Boolean, data: BackdropData) {
    val top = if (dark) Color(0xFF22101F) else Color(0xFFFFF5F7)
    val mid = if (dark) Color(0xFF4A1F3A) else Color(0xFFFFE1E8)
    val bottom = if (dark) Color(0xFF1A0C17) else Color(0xFFFFF0F2)
    drawRect(Brush.verticalGradient(listOf(top, mid, bottom)))
    val glow = if (dark) 0.18f else 0.30f
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFF9EBB).copy(alpha = glow), Color.Transparent), center = Offset(size.width * 0.2f, size.height * 0.25f), radius = size.width * 0.75f),
        size.width * 0.75f, Offset(size.width * 0.2f, size.height * 0.25f))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFD6A5).copy(alpha = glow * 0.9f), Color.Transparent), center = Offset(size.width * 0.85f, size.height * 0.7f), radius = size.width * 0.7f),
        size.width * 0.7f, Offset(size.width * 0.85f, size.height * 0.7f))
    for (s in data.stars.take(34)) {
        val tw = 0.3f + 0.6f * (0.5f + 0.5f * sin(t * s.speed * 1.4f + s.phase))
        drawCircle(Color(0xFFFFF0F5).copy(alpha = (tw * if (dark) 0.5f else 0.6f).coerceIn(0f, 1f)), s.r * size.width * 0.0012f,
            Offset(s.x * size.width, s.y * size.height))
    }
    drawPetals(t, data, if (dark) 0.85f else 0.72f)
}

private fun DrawScope.drawForestFireflies(t: Float, dark: Boolean, data: BackdropData) {
    val top = if (dark) Color(0xFF04130F) else Color(0xFFEAF7F0)
    val mid = if (dark) Color(0xFF0B2B22) else Color(0xFFC7EBDD)
    val bottom = if (dark) Color(0xFF04100D) else Color(0xFFF3FBF7)
    drawRect(Brush.verticalGradient(listOf(top, mid, bottom)))
    val glow = if (dark) 0.18f else 0.22f
    drawCircle(Brush.radialGradient(listOf(Color(0xFF34D399).copy(alpha = glow), Color.Transparent), center = Offset(size.width * 0.25f, size.height * 0.35f), radius = size.width * 0.7f),
        size.width * 0.7f, Offset(size.width * 0.25f, size.height * 0.35f))
    drawCircle(Brush.radialGradient(listOf(Color(0xFF0EA5E9).copy(alpha = glow * 0.8f), Color.Transparent), center = Offset(size.width * 0.8f, size.height * 0.6f), radius = size.width * 0.65f),
        size.width * 0.65f, Offset(size.width * 0.8f, size.height * 0.6f))
    // Soft hills at the bottom.
    for (layer in 0 until 2) {
        val hill = Path()
        val baseY = size.height * (0.78f + layer * 0.08f)
        hill.moveTo(0f, size.height)
        for (x in 0..20) {
            val fx = x / 20f
            val y = baseY + sin(fx * (4.4f + layer) + layer * 1.8f) * size.height * 0.05f
            hill.lineTo(fx * size.width, y)
        }
        hill.lineTo(size.width, size.height)
        hill.close()
        drawPath(hill, color = (if (dark) Color(0xFF02120D) else Color(0xFF9FD8C6)).copy(alpha = if (dark) 0.55f else 0.35f))
    }
    drawFirefliesEffect(t, data, if (dark) 1f else 0.65f)
}
