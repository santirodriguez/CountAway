package com.santiagorodriguez.countaway.widget

import android.view.View
import android.util.TypedValue
import android.widget.RemoteViews
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.ArrivalMood
import kotlin.math.ceil

internal data class WidgetPresentation(
    val countText: String,
    val unitRes: Int?,
    val milestone: String?,
    val showUnit: Boolean,
    val showMilestone: Boolean,
    val showDate: Boolean,
    val showIcon: Boolean,
    val showTitle: Boolean,
    val titleMaxLines: Int,
)

internal data class WidgetPlaceholderPresentation(
    val showIcon: Boolean,
    val showTitle: Boolean,
    val showUnit: Boolean,
    val titleMaxLines: Int,
)

internal object WidgetPresentationResolver {
    fun placeholder(
        size: WidgetSize,
        fontScale: Float,
        heightDp: Int = WidgetPreviewSizing.representative(size).heightDp,
    ) = WidgetPlaceholderPresentation(
        showIcon = size == WidgetSize.SHORT || (size == WidgetSize.LARGE && fontScale < 1.3f),
        showTitle = size != WidgetSize.COMPACT || fontScale < 1.3f,
        showUnit = when (size) {
            WidgetSize.STANDARD -> fontScale < 1.3f
            WidgetSize.LARGE -> fontScale < 1.75f
            else -> false
        },
        titleMaxLines = if (size == WidgetSize.SHORT) shortTitleLines(heightDp, fontScale) else 1,
    )

    fun resolve(
        content: WidgetEventContent,
        size: WidgetSize,
        fontScale: Float,
        heightDp: Int = WidgetPreviewSizing.representative(size).heightDp,
        customization: WidgetCustomization = WidgetCustomization.DEFAULT,
    ): WidgetPresentation {
        val largeFont = fontScale >= LARGE_FONT_SCALE
        val milestone = content.status?.let(ArrivalMood::marker)
        val showUnit = (size == WidgetSize.STANDARD || size == WidgetSize.LARGE) &&
            !largeFont && (size != WidgetSize.LARGE || heightDp >=
                if (fontScale >= 1.3f) 165 else 130)
        val showMilestone = milestone != null &&
            size != WidgetSize.SHORT && size != WidgetSize.COMPACT && fontScale < 1.3f
        // Date is a secondary detail: do not compress the number on a short 2x2 host.
        val showDate = size == WidgetSize.LARGE && fontScale < DATE_HIDE_FONT_SCALE &&
            heightDp >= (if (fontScale >= 1.3f) 210 else 155)
        val compactCountHeight = ceil(28 * fontScale).toInt()
        val compactLineHeight = ceil(14 * fontScale).toInt()
        // Large accessibility fonts may use every title row. Still keep the
        // fixed-size event icon when it fits beside the essential count.
        val compactIconFits = customization.showIcon && heightDp >= 8 + compactCountHeight +
            (if (largeFont || !customization.showTitle) 0 else compactLineHeight) + 16
        val compactTitleLines = ((heightDp - 8 - compactCountHeight -
            if (compactIconFits) 16 else 0) / compactLineHeight).coerceIn(0, 3)
        val showIcon = customization.showIcon && when (size) {
            WidgetSize.COMPACT -> compactIconFits
            WidgetSize.SHORT -> fontScale < LARGE_FONT_SCALE || content.countTextFor(WidgetSize.SHORT, false).length <= 5
            WidgetSize.LARGE -> milestone == null &&
                (fontScale < 1.3f || (fontScale < 1.6f && heightDp >= 205))
            else -> fontScale < 1.3f && milestone == null
        }
        // Reserve space for the count and visible details before allowing another title line.
        // Width alone cannot tell a minimum-size widget from a narrow, tall launcher cell.
        val titleMaxLines = when (size) {
            WidgetSize.COMPACT -> compactTitleLines.coerceAtLeast(1)
            WidgetSize.SHORT -> shortTitleLines(heightDp, fontScale)
            WidgetSize.STANDARD, WidgetSize.LARGE -> {
                val isLarge = size == WidgetSize.LARGE
                val padding = if (isLarge) 24 else 20
                val count = ceil((if (isLarge) 22 else 20) * fontScale).toInt()
                // In the expanded card the icon shares a row with the title.
                val icon = if (showIcon && !isLarge) 25 else 0
                // Both detail TextViews allow two lines (including localized labels/dates).
                // Reserve their full height before giving the title another line.
                val unit = if (showUnit) 2 * ceil((if (isLarge) 20 else 16) * fontScale).toInt() else 0
                val marker = if (showMilestone) ceil((if (isLarge) 17 else 14) * fontScale).toInt() else 0
                val date = if (showDate) 2 * ceil(20 * fontScale).toInt() + 4 else 0
                val line = ceil((if (isLarge) 22 else 18) * fontScale).toInt()
                ((heightDp - padding - count - icon - unit - marker - date) / line).coerceIn(1, 2)
            }
        }

        // Replace the old marker with background artwork. Only restore the event icon
        // when it fits without taking away any title line available in the old layout.
        val restoreArrivalIcon = if (customization.showIcon && showMilestone) {
            val large = size == WidgetSize.LARGE
            val fixed = (if (large) 28 else 20) + ceil((if (large) 22 else 20) * fontScale).toInt() +
                (if (showUnit) 2 * ceil((if (large) 20 else 16) * fontScale).toInt() else 0) +
                (if (showDate) 2 * ceil(20 * fontScale).toInt() + 4 else 0)
            val title = if (customization.showTitle) titleMaxLines * ceil((if (large) 22 else 18) * fontScale).toInt() else 0
            heightDp >= fixed + title + if (large) 35 else 25
        } else false

        return WidgetPresentation(
            countText = content.countTextFor(size, showUnit),
            unitRes = content.unitRes,
            milestone = null,
            showUnit = showUnit,
            showMilestone = false,
            showDate = showDate,
            showIcon = showIcon || restoreArrivalIcon,
            showTitle = customization.showTitle && (size != WidgetSize.COMPACT || compactTitleLines > 0),
            titleMaxLines = titleMaxLines,
        )
    }

    private const val LARGE_FONT_SCALE = 1.75f
    private const val DATE_HIDE_FONT_SCALE = 1.50f

    private fun shortTitleLines(heightDp: Int, fontScale: Float): Int =
        ((heightDp - 6) / ceil(14 * fontScale).toInt()).coerceIn(1, 2)
}

internal object WidgetLayoutResolver {
    fun layoutRes(size: WidgetSize, countOnly: Boolean = false): Int = if (countOnly) {
        R.layout.widget_countdown_count_only
    } else when (size) {
        WidgetSize.COMPACT -> R.layout.widget_countdown_compact
        WidgetSize.SHORT -> R.layout.widget_countdown_short
        WidgetSize.STANDARD -> R.layout.widget_countdown_standard
        WidgetSize.LARGE -> R.layout.widget_countdown_large
    }
}

internal object WidgetRemoteViewsPresentation {
    fun applyColors(views: RemoteViews, theme: WidgetTheme, countOnly: Boolean) {
        views.setTextColor(R.id.widgetCount, theme.countTextColor)
        if (countOnly) return
        views.setInt(R.id.widgetIcon, "setColorFilter", theme.iconColor)
        views.setTextColor(R.id.widgetTitle, theme.primaryTextColor)
        views.setTextColor(R.id.widgetMilestone, theme.secondaryTextColor)
        views.setTextColor(R.id.widgetUnit, theme.secondaryTextColor)
        views.setTextColor(R.id.widgetDate, theme.secondaryTextColor)
    }


    fun applyPlaceholder(
        views: RemoteViews,
        size: WidgetSize,
        fontScale: Float,
        title: String,
        action: String,
        countText: String,
        heightDp: Int = WidgetPreviewSizing.representative(size).heightDp,
    ) {
        val presentation = WidgetPresentationResolver.placeholder(size, fontScale, heightDp)
        if (size == WidgetSize.LARGE) views.setViewVisibility(R.id.widgetCardHeader, View.VISIBLE)
        views.setImageViewResource(R.id.widgetIcon, R.drawable.ic_event_calendar)
        views.setTextViewText(R.id.widgetTitle, title)
        resetCompactTitle(views, size)
        views.setTextViewText(R.id.widgetCount, countText)
        views.setTextViewText(R.id.widgetUnit, action)
        views.setTextViewText(R.id.widgetDate, "")
        views.setTextViewText(R.id.widgetMilestone, "")
        views.setInt(R.id.widgetTitle, "setMaxLines", presentation.titleMaxLines)
        views.setViewVisibility(R.id.widgetIcon, if (presentation.showIcon) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetTitle, if (presentation.showTitle) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetUnit, if (presentation.showUnit) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetDate, View.GONE)
        views.setViewVisibility(R.id.widgetMilestone, View.GONE)
    }

    fun applyEvent(
        context: android.content.Context,
        views: RemoteViews,
        content: WidgetEventContent,
        size: WidgetSize,
        fontScale: Float,
        heightDp: Int = WidgetPreviewSizing.representative(size).heightDp,
        widthDp: Int = WidgetPreviewSizing.representative(size).widthDp,
        customization: WidgetCustomization = WidgetCustomization.DEFAULT,
    ) {
        views.setContentDescription(R.id.widgetRoot, content.description(context))
        if (customization.daysCountOnly) {
            views.setTextViewText(R.id.widgetCount, content.countOnlyText(context, customization.numbersOnly))
            return
        }
        val presentation = WidgetPresentationResolver.resolve(content, size, fontScale, heightDp, customization)
        if (size == WidgetSize.LARGE) {
            views.setViewVisibility(R.id.widgetCardHeader,
                if (presentation.showIcon || presentation.showTitle) View.VISIBLE else View.GONE)
        }
        resetCompactTitle(views, size)
        views.setViewVisibility(R.id.widgetIcon, if (presentation.showIcon) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetTitle, if (presentation.showTitle) View.VISIBLE else View.GONE)
        views.setInt(R.id.widgetTitle, "setMaxLines", presentation.titleMaxLines)
        views.setImageViewResource(R.id.widgetIcon, content.iconRes)
        views.setTextViewText(R.id.widgetTitle, content.title)
        if (size == WidgetSize.COMPACT && presentation.showTitle &&
            WidgetCompactTitleFitter.isSingleWord(content.title)
        ) {
            val fitted = WidgetCompactTitleFitter.fit(
                context, content.title, widthDp, presentation.titleMaxLines,
            )
            views.setInt(R.id.widgetTitle, "setMaxLines", fitted.maxLines)
            views.setTextViewTextSize(R.id.widgetTitle, TypedValue.COMPLEX_UNIT_SP, fitted.sizeSp)
            views.setTextViewText(R.id.widgetTitle, fitted.text)
        }
        views.setTextViewText(R.id.widgetCount, presentation.countText)
        views.setTextViewText(R.id.widgetUnit, presentation.unitRes?.let(context::getString).orEmpty())
        views.setTextViewText(R.id.widgetDate, content.dateText(context))
        views.setTextViewText(R.id.widgetMilestone, presentation.milestone.orEmpty())
        views.setViewVisibility(R.id.widgetUnit, if (presentation.showUnit) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetMilestone, if (presentation.showMilestone) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widgetDate, if (presentation.showDate) View.VISIBLE else View.GONE)
    }

    private fun resetCompactTitle(views: RemoteViews, size: WidgetSize) {
        if (size == WidgetSize.COMPACT) {
            views.setTextViewTextSize(R.id.widgetTitle, TypedValue.COMPLEX_UNIT_SP,
                WidgetCompactTitleFitter.normalSizeSp)
        }
    }
}
