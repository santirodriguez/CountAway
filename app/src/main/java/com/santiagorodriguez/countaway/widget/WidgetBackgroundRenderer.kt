package com.santiagorodriguez.countaway.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import android.widget.RemoteViews
import com.santiagorodriguez.countaway.R
import kotlin.math.roundToInt

object WidgetBackgroundRenderer {
    internal fun applySolid(views: RemoteViews, imageId: Int, solidColor: Int?): Boolean {
        // A transparent filter in SRC_ATOP mode restores the preset when a host reuses its views.
        views.setInt(imageId, "setColorFilter", solidColor ?: Color.TRANSPARENT)
        if (solidColor == null) return false
        views.setImageViewResource(imageId, R.drawable.widget_background_solid)
        return true
    }

    internal fun renderShareRidge(
        dark: Boolean,
        sizePx: Int,
    ): Bitmap {
        require(sizePx > 0)
        return renderRidge(
            width = sizePx,
            height = sizePx,
            scaledDensity = sizePx / 360f,
            dark = dark,
            shareComposition = true,
        )
    }

    fun render(
        context: Context,
        background: WidgetBackground,
        dark: Boolean,
        widthDp: Int,
        heightDp: Int,
        hideHorizonDisc: Boolean = false,
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val rawWidth = (widthDp.coerceAtLeast(1) * density).roundToInt().coerceAtLeast(1)
        val rawHeight = (heightDp.coerceAtLeast(1) * density).roundToInt().coerceAtLeast(1)
        val maxRawDimension = maxOf(rawWidth, rawHeight)
        val scale = if (maxRawDimension > MAX_BITMAP_DIMENSION_PX) {
            MAX_BITMAP_DIMENSION_PX.toFloat() / maxRawDimension
        } else {
            1f
        }
        val width = (rawWidth * scale).roundToInt().coerceAtLeast(1)
        val height = (rawHeight * scale).roundToInt().coerceAtLeast(1)
        val scaledDensity = density * scale

        if (background == WidgetBackground.MONOGRAM) {
            return renderRidge(width, height, scaledDensity, dark)
        }

        val configuration = Configuration(context.resources.configuration)
        val nightMode = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        configuration.uiMode =
            (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        val appearanceContext = context.createConfigurationContext(configuration)
        val drawable = requireNotNull(
            appearanceContext.getDrawable(background.drawableRes(dark)),
        ).mutate()

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            // Draw XML shapes at full logical density, then downsample the whole
            // result uniformly. Scaling only the bounds enlarges 20dp corners
            // and 1dp strokes when the host stretches a capped bitmap.
            canvas.save()
            canvas.scale(scale, scale)
            drawable.setBounds(0, 0, rawWidth, rawHeight)
            drawable.draw(canvas)
            canvas.restore()

            canvas.save()
            canvas.clipPath(
                roundedClip(
                    width = width.toFloat(),
                    height = height.toFloat(),
                    radius = 20f * scaledDensity,
                ),
            )
            drawAccent(
                canvas = canvas,
                background = background,
                dark = dark,
                width = width.toFloat(),
                height = height.toFloat(),
                density = scaledDensity,
                hideHorizonDisc = hideHorizonDisc,
            )
            canvas.restore()
        }
    }

    private fun drawAccent(
        canvas: Canvas,
        background: WidgetBackground,
        dark: Boolean,
        width: Float,
        height: Float,
        density: Float,
        hideHorizonDisc: Boolean,
    ) {
        when (background) {
            WidgetBackground.MIST -> drawMist(canvas, dark, width, height)
            WidgetBackground.HORIZON -> drawHorizon(canvas, dark, width, height, density, hideHorizonDisc)
            WidgetBackground.FOREST -> drawForest(canvas, dark, width, height)
            WidgetBackground.SUNSET -> drawSunset(canvas, dark, width, height, density)
            WidgetBackground.PULSE -> drawPulse(canvas, dark, width, height, density)
            WidgetBackground.BREEZE -> drawBreeze(canvas, dark, width, height, density)
            WidgetBackground.EMBER -> drawEmber(canvas, dark, width, height, density)
            else -> Unit
        }
    }

    private fun drawMist(canvas: Canvas, dark: Boolean, width: Float, height: Float) {
        val tint = if (dark) 0x00B5DBF5 else 0x005383A1
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(width * .89f, height * .18f, minOf(width, height) * .72f,
            if (dark) 0x305FC2E8 else 0x76FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
        for (layer in 0..2) {
            val y = height * (.54f + layer * .15f)
            val bank = Path().apply {
                moveTo(0f, y)
                cubicTo(width * .28f, y - height * .23f, width * .62f, y + height * .22f,
                    width, y - height * .08f)
                lineTo(width, height)
                lineTo(0f, height)
                close()
            }
            paint.shader = LinearGradient(0f, y - height * .12f, 0f, y + height * .23f,
                tint or ((24 + layer * 5) shl 24), tint, Shader.TileMode.CLAMP)
            canvas.save()
            if (layer == 1) canvas.scale(-1f, 1f, width / 2, height / 2)
            canvas.drawPath(bank, paint)
            canvas.restore()
        }
    }

    private fun drawHorizon(
        canvas: Canvas,
        dark: Boolean,
        width: Float,
        height: Float,
        density: Float,
        hideDisc: Boolean,
    ) {
        val horizonColor = if (dark) Color.rgb(173, 211, 238) else Color.rgb(102, 145, 173)
        val celestialColor = if (dark) Color.rgb(220, 234, 255) else Color.rgb(236, 166, 78)
        val stroke = accentStroke(width, height, density)
        val horizonY = height * 0.76f
        val discRadius = minOf(width, height) * if (dark) 0.105f else 0.085f
        val discX = width * if (dark) 0.79f else 0.73f
        val discY = height * if (dark) 0.63f else 0.72f

        val hills = Path().apply {
            moveTo(0f, horizonY)
            quadTo(width * .18f, height * .54f, width * .42f, height * .72f)
            cubicTo(width * .58f, height * .81f, width * .87f, height * .55f, width, height * .67f)
            lineTo(width, horizonY)
            close()
        }
        canvas.drawPath(hills, fillPaint(horizonColor, if (dark) 14 else 12))
        // Keep the compact clock clear of both the disc and its reflection.
        if (!hideDisc) {
            for (i in 0..2) {
                val y = horizonY + height * (.035f + i * .045f)
                val half = discRadius * (1f - .27f * i)
                canvas.drawLine(discX - half, y, discX + half, y,
                    accentPaint(celestialColor, 38 - 8 * i, stroke))
            }
            canvas.drawCircle(
                discX,
                discY,
                discRadius,
                fillPaint(celestialColor, if (dark) 38 else 35),
            )
        }
        canvas.drawLine(
            -width * 0.03f,
            horizonY,
            width * 1.03f,
            horizonY,
            accentPaint(horizonColor, if (dark) 29 else 18, stroke * 1.12f),
        )
        canvas.drawPath(
            Path().apply {
                moveTo(-width * 0.04f, height * 0.85f)
                cubicTo(
                    width * 0.20f, height * 0.80f,
                    width * 0.38f, height * 0.88f,
                    width * 0.58f, height * 0.83f,
                )
                cubicTo(
                    width * 0.76f, height * 0.79f,
                    width * 0.92f, height * 0.86f,
                    width * 1.04f, height * 0.82f,
                )
            },
            accentPaint(horizonColor, if (dark) 17 else 12, stroke * 0.78f),
        )
    }

    private fun drawSunset(
        canvas: Canvas,
        dark: Boolean,
        width: Float,
        height: Float,
        density: Float,
    ) {
        val sunColor = if (dark) Color.rgb(255, 174, 96) else Color.rgb(224, 112, 48)
        val hazeColor = if (dark) Color.rgb(238, 126, 112) else Color.rgb(161, 69, 99)
        val stroke = accentStroke(width, height, density)
        val horizonY = height * 0.78f
        val radius = minOf(width, height) * if (dark) 0.12f else 0.16f
        val sunX = width * if (dark) 0.72f else 0.78f
        val sunY = height * if (dark) 0.765f else 0.86f

        canvas.drawCircle(
            sunX,
            sunY,
            radius,
            fillPaint(sunColor, if (dark) 24 else 24),
        )
        floatArrayOf(0.70f, 0.78f, 0.86f).forEachIndexed { index, y ->
            val inset = width * (0.06f + index * 0.05f)
            canvas.drawLine(
                inset,
                height * y,
                width - inset * 0.55f,
                height * y,
                accentPaint(
                    hazeColor,
                    if (dark) 14 - index * 2 else 15 - index * 2,
                    stroke * (1.1f - index * 0.12f),
                ),
            )
        }
        canvas.drawLine(
            -width * 0.03f,
            horizonY,
            width * 1.03f,
            horizonY,
            accentPaint(sunColor, if (dark) 18 else 18, stroke * 0.9f),
        )
    }

    private fun drawForest(canvas: Canvas, dark: Boolean, width: Float, height: Float) {
        // Keep tree proportions independent of the host aspect ratio.
        val scale = minOf(height, width * 1.25f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = RadialGradient(width * .75f, height * .64f, scale * .58f,
            if (dark) 0x287BDBA9 else 0x68FFF7D7, 0x00FFF7D7, Shader.TileMode.CLAMP)
        canvas.drawPaint(paint)
        paint.shader = null
        val sizes = floatArrayOf(.72f, 1f, .59f, .83f, .66f, .94f, .53f)
        for (layer in 0..2) {
            val step = scale * (.052f + layer * .037f)
            val base = height - scale * (.16f - layer * .08f)
            val trees = Path()
            val count = (width / step).toInt().coerceAtMost(120) + 1
            for (i in 0..count) {
                val x = width * i / count
                val edge = kotlin.math.abs(2f * x / width - 1f)
                val h = scale * (.13f + layer * .07f + edge * edge * .22f) *
                    sizes[(i + layer * 3) % sizes.size]
                val top = base - h
                trees.moveTo(x, top)
                for (tier in 1..4) {
                    val y = top + h * (.18f + tier * .19f)
                    val spread = h * (.048f + tier * .041f)
                    trees.lineTo(x + spread, y)
                    trees.lineTo(x + spread * .43f, y - h * .04f)
                }
                trees.lineTo(x + h * .028f, base)
                trees.lineTo(x - h * .028f, base)
                for (tier in 4 downTo 1) {
                    val y = top + h * (.18f + tier * .19f)
                    val spread = h * (.048f + tier * .041f)
                    trees.lineTo(x - spread * .43f, y - h * .04f)
                    trees.lineTo(x - spread, y)
                }
                trees.close()
            }
            trees.addRect(0f, base, width, height, Path.Direction.CW)
            paint.color = if (dark && layer == 0) 0xFFA6E3C3.toInt() else 0xFF032F24.toInt()
            paint.alpha = if (dark) 28 + layer * 45 else 12 + layer * 9
            canvas.drawPath(trees, paint)
        }
    }

    private fun drawPulse(
        canvas: Canvas,
        dark: Boolean,
        width: Float,
        height: Float,
        density: Float,
    ) {
        val color = if (dark) Color.rgb(233, 197, 255) else Color.rgb(55, 42, 66)
        val stroke = accentStroke(width, height, density)
        val centerX = width * 0.88f
        val centerY = height * 0.22f
        val baseRadius = minOf(width, height) * 0.17f

        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(centerX, centerY, baseRadius * 2.5f,
                if (dark) 0x24CC88FF else 0x22EC75B9, 0x00CC88FF, Shader.TileMode.CLAMP)
        }
        canvas.drawCircle(centerX, centerY, baseRadius * 2.5f, glow)
        floatArrayOf(.82f, 1.58f, 2.42f).forEachIndexed { index, multiplier ->
            val radius = baseRadius * multiplier
            canvas.drawArc(
                RectF(centerX - radius, centerY - radius, centerX + radius, centerY + radius),
                96f,
                205f,
                false,
                accentPaint(
                    color,
                    if (dark) 37 - index * 7 else 26 - index * 5,
                    stroke * (1.42f - .32f * index),
                ),
            )
        }
        canvas.drawCircle(
            centerX,
            centerY,
            maxOf(1.7f * density, minOf(width, height) * 0.017f),
            fillPaint(color, if (dark) 39 else 31),
        )
    }

    private fun drawBreeze(
        canvas: Canvas,
        dark: Boolean,
        width: Float,
        height: Float,
        density: Float,
    ) {
        val color = if (dark) Color.rgb(169, 231, 255) else Color.rgb(7, 88, 117)
        val stroke = accentStroke(width, height, density)
        val starts = floatArrayOf(0.45f, 0.56f, 0.68f, 0.80f)

        starts.forEachIndexed { index, y ->
            val path = Path().apply {
                moveTo(-width * 0.04f, height * y)
                cubicTo(
                    width * 0.20f, height * (y - 0.18f),
                    width * 0.42f, height * (y + 0.13f),
                    width * 0.64f, height * (y - 0.01f),
                )
                cubicTo(
                    width * 0.79f, height * (y - 0.11f),
                    width * 0.91f, height * (y + 0.04f),
                    width * 1.04f, height * (y - 0.08f),
                )
            }
            canvas.drawPath(
                path,
                accentPaint(
                    color,
                    if (dark) 19 + index * 3 else 14 + index * 3,
                    stroke * if (index == 1) 1.65f else 0.86f,
                ),
            )
        }
    }

    private fun drawEmber(
        canvas: Canvas,
        dark: Boolean,
        width: Float,
        height: Float,
        density: Float,
    ) {
        val color = if (dark) Color.rgb(255, 217, 160) else Color.rgb(124, 65, 0)
        val stroke = accentStroke(width, height, density)

        canvas.drawPath(
            Path().apply {
                moveTo(width * 0.46f, height * 1.04f)
                cubicTo(
                    width * 0.68f, height * 0.89f,
                    width * 0.76f, height * 0.62f,
                    width * 0.89f, height * 0.47f,
                )
                cubicTo(
                    width * 0.97f, height * 0.38f,
                    width * 0.96f, height * 0.23f,
                    width * 0.90f, height * 0.06f,
                )
            },
            accentPaint(color, if (dark) 32 else 24, stroke),
        )
        canvas.drawPath(
            Path().apply {
                moveTo(width * 0.57f, height * 1.03f)
                cubicTo(
                    width * 0.70f, height * 0.82f,
                    width * 0.68f, height * 0.69f,
                    width * 0.78f, height * 0.53f,
                )
            },
            accentPaint(color, if (dark) 23 else 18, stroke * 0.76f),
        )

        val dots = arrayOf(
            0.69f to 0.74f,
            0.79f to 0.58f,
            0.86f to 0.43f,
            0.91f to 0.27f,
        )
        dots.forEachIndexed { index, (x, y) ->
            canvas.drawCircle(
                width * x,
                height * y,
                maxOf(1.2f * density, minOf(width, height) * (0.009f + index * 0.0015f)),
                fillPaint(color, if (dark) 27 else 21),
            )
        }
        drawSpark(
            canvas = canvas,
            centerX = width * 0.86f,
            centerY = height * 0.19f,
            radius = minOf(width, height) * 0.037f,
            color = color,
            alpha = if (dark) 31 else 23,
        )
    }

    private fun renderRidge(
        width: Int,
        height: Int,
        scaledDensity: Float,
        dark: Boolean,
        shareComposition: Boolean = false,
    ): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        val radius = 20f * scaledDensity
        val stroke = maxOf(1f, scaledDensity)
        val rect = RectF(stroke / 2f, stroke / 2f, width - stroke / 2f, height - stroke / 2f)
        val surface = if (dark) Color.rgb(7, 22, 47) else Color.rgb(248, 251, 255)
        val border = if (dark) Color.rgb(36, 69, 102) else Color.rgb(213, 224, 236)

        canvas.drawRoundRect(rect, radius, radius, fillPaint(surface, 255))
        canvas.drawRoundRect(
            rect,
            radius,
            radius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                color = border
            },
        )

        canvas.save()
        canvas.clipPath(roundedClip(width.toFloat(), height.toFloat(), radius))

        val minDimension = minOf(width, height).toFloat()
        val baseStroke = (minDimension * 0.055f).coerceIn(
            3.2f * scaledDensity,
            10f * scaledDensity,
        )
        val colors = if (dark) {
            intArrayOf(
                Color.rgb(248, 251, 255),
                Color.rgb(73, 145, 255),
                Color.rgb(159, 197, 255),
            )
        } else {
            intArrayOf(
                Color.rgb(255, 255, 255),
                Color.rgb(50, 132, 238),
                Color.rgb(20, 55, 112),
            )
        }
        val startYs = if (shareComposition) {
            floatArrayOf(0.79f, 0.86f, 0.93f)
        } else {
            floatArrayOf(0.39f, 0.50f, 0.61f)
        }
        val centerYs = if (shareComposition) {
            floatArrayOf(0.91f, 0.96f, 1.00f)
        } else {
            floatArrayOf(0.72f, 0.81f, 0.89f)
        }

        startYs.forEachIndexed { index, startY ->
            val path = Path().apply {
                moveTo(-width * 0.02f, height * startY)
                cubicTo(
                    width * 0.18f, height * (startY + 0.03f),
                    width * 0.34f, height * (centerYs[index] - 0.08f),
                    width * 0.50f, height * centerYs[index],
                )
                cubicTo(
                    width * 0.66f, height * (centerYs[index] - 0.08f),
                    width * 0.82f, height * (startY + 0.03f),
                    width * 1.02f, height * startY,
                )
            }
            canvas.drawPath(
                path,
                accentPaint(
                    colors[index],
                    if (dark) 42 - index * 4 else 36 - index * 3,
                    baseStroke * if (index == 1) 1.15f else 0.84f,
                ),
            )
        }
        canvas.restore()
    }

    private fun drawSpark(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        radius: Float,
        color: Int,
        alpha: Int,
    ) {
        canvas.drawPath(
            Path().apply {
                moveTo(centerX, centerY - radius)
                cubicTo(
                    centerX + radius * 0.15f, centerY - radius * 0.18f,
                    centerX + radius * 0.18f, centerY - radius * 0.15f,
                    centerX + radius, centerY,
                )
                cubicTo(
                    centerX + radius * 0.18f, centerY + radius * 0.15f,
                    centerX + radius * 0.15f, centerY + radius * 0.18f,
                    centerX, centerY + radius,
                )
                cubicTo(
                    centerX - radius * 0.15f, centerY + radius * 0.18f,
                    centerX - radius * 0.18f, centerY + radius * 0.15f,
                    centerX - radius, centerY,
                )
                cubicTo(
                    centerX - radius * 0.18f, centerY - radius * 0.15f,
                    centerX - radius * 0.15f, centerY - radius * 0.18f,
                    centerX, centerY - radius,
                )
                close()
            },
            fillPaint(color, alpha),
        )
    }

    private fun roundedClip(width: Float, height: Float, radius: Float): Path =
        Path().apply {
            addRoundRect(
                RectF(0f, 0f, width, height),
                radius,
                radius,
                Path.Direction.CW,
            )
        }

    private fun accentStroke(width: Float, height: Float, density: Float): Float =
        maxOf(1.1f * density, minOf(width, height) * 0.018f)

    private fun accentPaint(color: Int, alpha: Int, strokeWidth: Float): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.strokeWidth = strokeWidth
            this.color = color
            this.alpha = alpha.coerceIn(0, 255)
        }

    private fun fillPaint(color: Int, alpha: Int): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = color
            this.alpha = alpha.coerceIn(0, 255)
        }

    private const val MAX_BITMAP_DIMENSION_PX = 360
}
