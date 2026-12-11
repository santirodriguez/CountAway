package com.santiagorodriguez.countaway.widget

import kotlin.math.roundToInt

internal data class WidgetPreviewDimensions(
    val widthDp: Int,
    val heightDp: Int,
) {
    val size: WidgetSize
        get() = WidgetSize.fromDimensions(widthDp, heightDp)
}

internal data class WidgetPreviewPixels(
    val width: Int,
    val height: Int,
)

internal object WidgetPreviewSizing {
    /** A typical 1x1 host slot, not the minimum-resize stress fixture. */
    val defaultDays = WidgetPreviewDimensions(90, 90)

    // A representative one-row launcher slot. The provider minimum is for tight hosts.
    val defaultTime = WidgetPreviewDimensions(180, 96)
    val orderedSizes: List<WidgetSize> = listOf(
        WidgetSize.COMPACT,
        WidgetSize.SHORT,
        WidgetSize.STANDARD,
        WidgetSize.LARGE,
    )

    fun representative(size: WidgetSize): WidgetPreviewDimensions = when (size) {
        WidgetSize.COMPACT -> WidgetPreviewDimensions(56, 50)
        WidgetSize.SHORT -> WidgetPreviewDimensions(180, 50)
        WidgetSize.STANDARD -> WidgetPreviewDimensions(160, 100)
        WidgetSize.LARGE -> WidgetPreviewDimensions(240, 160)
    }

    fun fit(
        containerWidth: Int,
        containerHeight: Int,
        dimensions: WidgetPreviewDimensions,
    ): WidgetPreviewPixels {
        if (containerWidth <= 0 || containerHeight <= 0) {
            return WidgetPreviewPixels(1, 1)
        }

        val scale = minOf(
            containerWidth.toFloat() / dimensions.widthDp,
            containerHeight.toFloat() / dimensions.heightDp,
        )
        return WidgetPreviewPixels(
            width = (dimensions.widthDp * scale).roundToInt().coerceAtLeast(1),
            height = (dimensions.heightDp * scale).roundToInt().coerceAtLeast(1),
        )
    }
}
