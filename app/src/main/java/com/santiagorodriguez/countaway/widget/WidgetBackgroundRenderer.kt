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

    // Scale the painted edge independently of the widget body. Tall hosts keep
    // a shallow illustration and the central reading area stays quiet.
    private class EdgeArt(private val canvas: Canvas, private val dark: Boolean) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        fun layer(light: IntArray, night: IntArray, contour: Path.() -> Unit) {
            val colors = if (dark) night else light
            for (i in colors.indices) colors[i] = colors[i] or Color.BLACK
            paint.shader = LinearGradient(0f, 0f, 100f, 0f, colors, null, Shader.TileMode.CLAMP)
            path.rewind()
            path.contour()
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    private fun paintEdge(
        canvas: Canvas, dark: Boolean, width: Float, height: Float,
        top: Boolean, draw: EdgeArt.() -> Unit,
    ): Float {
        val depth = minOf(width * .86f, height * .80f)
        val offset = if (top) 0f else height - depth
        canvas.save()
        canvas.translate(0f, offset)
        canvas.scale(width / 100f, depth / 100f)
        EdgeArt(canvas, dark).draw()
        canvas.restore()
        return depth
    }

    private fun drawBreeze(canvas: Canvas, dark: Boolean, width: Float, height: Float, density: Float) {
        val depth = paintEdge(canvas, dark, width, height, top = false) {
            layer(intArrayOf(0xA6EADC, 0xE2FBF9, 0x9BDFE6), intArrayOf(0x105064, 0x0E394F, 0x0A555E)) {
                moveTo(0f, 65f)
                cubicTo(24f, 45f, 38f, 96f, 69f, 73f)
                cubicTo(82f, 64f, 92f, 54f, 100f, 57f)
                lineTo(100f, 100f)
                lineTo(0f, 100f)
            }
            layer(intArrayOf(0x85DAE2, 0xB7EFF0, 0x80D8CF), intArrayOf(0x0B405C, 0x15516A, 0x005B63)) {
                moveTo(0f, 73f)
                cubicTo(21f, 55f, 46f, 97f, 74f, 76f)
                cubicTo(86f, 67f, 95f, 67f, 100f, 70f)
                lineTo(100f, 100f)
                lineTo(0f, 100f)
            }
            layer(intArrayOf(0xF6FFFF, 0xD5FFFF, 0xDFFFFC), intArrayOf(0x1C6176, 0x1B5366, 0x196269)) {
                moveTo(0f, 72f)
                cubicTo(24f, 57f, 42f, 95f, 73f, 76f)
                cubicTo(86f, 68f, 93f, 65f, 100f, 69f)
                cubicTo(92f, 66f, 87f, 68f, 74f, 77f)
                cubicTo(44f, 98f, 22f, 59f, 0f, 74f)
            }
            layer(intArrayOf(0x94D7F0, 0x8BDFE3, 0xB2F4E8), intArrayOf(0x123E61, 0x09506B, 0x0C5356)) {
                moveTo(0f, 90f)
                cubicTo(18f, 74f, 33f, 69f, 53f, 81f)
                cubicTo(77f, 96f, 84f, 70f, 100f, 76f)
                lineTo(100f, 100f)
                lineTo(0f, 100f)
            }
            layer(intArrayOf(0xD4FCFF, 0xB9F5F8, 0xA4E9E6), intArrayOf(0x185D75, 0x185F71, 0x166267)) {
                moveTo(0f, 91f)
                cubicTo(20f, 71f, 37f, 72f, 53f, 81f)
                cubicTo(33f, 70f, 18f, 77f, 0f, 93f)
            }
            layer(intArrayOf(0x88D6EE, 0xB4F4EA, 0x7DDADF), intArrayOf(0x123352, 0x0A405C, 0x09596C)) {
                moveTo(0f, 96f)
                cubicTo(23f, 75f, 41f, 104f, 66f, 91f)
                cubicTo(77f, 85f, 88f, 79f, 100f, 88f)
                lineTo(100f, 100f)
                lineTo(0f, 100f)
            }
        }
        val tint = if (dark) 0x166074 else 0xFFFFFF
        val unit = minOf(width, height, 160f * density)
        val ripple = accentPaint(tint, 210, unit * .009f)
        canvas.drawLine(width * .81f, height - depth * .32f, width * .89f, height - depth * .32f, ripple)
        canvas.drawLine(width * .86f, height - depth * .36f, width * .90f, height - depth * .36f, ripple)
    }

    private fun drawEmber(canvas: Canvas, dark: Boolean, width: Float, height: Float, density: Float) {
        val depth = paintEdge(canvas, dark, width, height, top = false) {
            layer(intArrayOf(0xFFC698, 0xFFDEAB, 0xFFC17F), intArrayOf(0x663137, 0x562531, 0x7C3E25)) {
                moveTo(0f, 62f)
                cubicTo(20f, 65f, 32f, 82f, 52f, 78f)
                cubicTo(69f, 74f, 84f, 51f, 100f, 57f)
                lineTo(100f, 100f)
                lineTo(0f, 100f)
            }
            layer(intArrayOf(0xFFE6AF, 0xFFF1C5, 0xFFD494), intArrayOf(0x84432B, 0x8B4929, 0x91441C)) {
                moveTo(36f, 80f)
                cubicTo(66f, 82f, 83f, 50f, 100f, 57f)
                cubicTo(80f, 55f, 76f, 80f, 36f, 80f)
            }
            layer(intArrayOf(0xFFA88A, 0xFFCC95, 0xFFE5AE), intArrayOf(0x732D34, 0x62242C, 0x944327)) {
                moveTo(0f, 68f)
                cubicTo(31f, 63f, 48f, 95f, 76f, 77f)
                quadTo(90f, 68f, 100f, 68f)
                lineTo(100f, 100f)
                lineTo(0f, 100f)
            }
            layer(intArrayOf(0xFFCB92, 0xFFEAB2, 0xFFBC87), intArrayOf(0x984023, 0x8B4220, 0x6F2D22)) {
                moveTo(0f, 68f)
                cubicTo(28f, 63f, 47f, 92f, 71f, 79f)
                cubicTo(47f, 96f, 22f, 67f, 0f, 72f)
            }
            layer(intArrayOf(0xFFAE94, 0xFFC593, 0xF6A492), intArrayOf(0x4C2031, 0x712C27, 0x502233)) {
                moveTo(0f, 92f)
                cubicTo(35f, 95f, 49f, 68f, 74f, 81f)
                quadTo(89f, 88f, 100f, 85f)
                lineTo(100f, 100f)
                lineTo(0f, 100f)
            }
            layer(intArrayOf(0xFFCF96, 0xFFE0A6, 0xFFB383), intArrayOf(0x79352A, 0x904321, 0x7A2C20)) {
                moveTo(8f, 92f)
                cubicTo(31f, 92f, 51f, 67f, 74f, 81f)
                cubicTo(49f, 70f, 40f, 99f, 8f, 92f)
            }
        }
        val tint = if (dark) 0x934322 else 0xFFC890
        val unit = minOf(width, height, 160f * density)
        val glow = fillPaint(tint, 240)
        canvas.drawCircle(width * .88f, height - depth * .60f, unit * .015f, glow)
        if (unit >= 80f * density) {
            canvas.drawCircle(width * .93f, height - depth * .69f, unit * .008f, glow)
            drawSpark(canvas, width * .82f, height - depth * .51f, unit * .019f, tint, 230)
        }
    }

    private fun drawPulse(canvas: Canvas, dark: Boolean, width: Float, height: Float, density: Float) {
        val depth = paintEdge(canvas, dark, width, height, top = true) {
            layer(intArrayOf(0xA0D6FF, 0xE4C8FF, 0xF8B7EA), intArrayOf(0x173E73, 0x48286A, 0x762761)) {
                moveTo(0f, 0f)
                lineTo(100f, 0f)
                lineTo(100f, 46f)
                cubicTo(72f, -11f, 54f, 44f, 27f, 22f)
                cubicTo(15f, 12f, 8f, 31f, 0f, 37f)
            }
            layer(intArrayOf(0xBDB1FE, 0xFFCBE9, 0xB8CFFF), intArrayOf(0x3B2474, 0x702A6A, 0x18376D)) {
                moveTo(0f, 0f)
                lineTo(100f, 0f)
                lineTo(100f, 24f)
                cubicTo(84f, 9f, 77f, 33f, 60f, 24f)
                cubicTo(31f, 8f, 22f, 7f, 0f, 48f)
            }
            layer(intArrayOf(0xF4DCFF, 0xFFF4FF, 0xFFDBF4), intArrayOf(0x513B8E, 0x82346C, 0x50489A)) {
                moveTo(0f, 48f)
                cubicTo(22f, 7f, 31f, 8f, 60f, 24f)
                cubicTo(30f, 10f, 25f, 11f, 0f, 52f)
            }
            layer(intArrayOf(0x89DDF8, 0xDDCFFF, 0xFFD9EA), intArrayOf(0x16587A, 0x342C76, 0x582459)) {
                moveTo(0f, 0f)
                lineTo(100f, 0f)
                lineTo(100f, 12f)
                cubicTo(65f, 6f, 59f, 34f, 36f, 13f)
                quadTo(20f, 0f, 0f, 26f)
            }
            layer(intArrayOf(0xB3F9FD, 0xF1DAFF, 0xF3B2DF), intArrayOf(0x1C567B, 0x6341A3, 0x7D356D)) {
                moveTo(0f, 26f)
                quadTo(20f, 0f, 36f, 13f)
                cubicTo(50f, 26f, 60f, 20f, 71f, 17f)
                cubicTo(58f, 24f, 48f, 26f, 36f, 15f)
                quadTo(20f, 4f, 0f, 30f)
            }
            layer(intArrayOf(0xDDDFFF, 0xF9D8F7, 0xE8C8FC), intArrayOf(0x201B51, 0x421B53, 0x442365)) {
                moveTo(0f, 0f)
                lineTo(100f, 0f)
                lineTo(100f, 7f)
                cubicTo(63f, 2f, 64f, 26f, 34f, 8f)
                quadTo(16f, -3f, 0f, 17f)
            }
        }
        val tint = if (dark) 0x683980 else 0xBCACEF
        val unit = minOf(width, height, 160f * density)
        drawSpark(canvas, width * .14f, depth * .45f, unit * .028f, tint, 255)
        if (unit >= 88f * density) {
            canvas.drawCircle(width * .19f, depth * .37f, unit * .007f, fillPaint(tint, 220))
            drawSpark(canvas, width * .91f, depth * .35f, unit * .015f, tint, 220)
        }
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
