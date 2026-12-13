package com.santiagorodriguez.countaway.widget

data class WidgetCustomization(
    val countRgb: Int? = null,
    val titleRgb: Int? = null,
    val solidRgb: Int? = null,
    val showIcon: Boolean = true,
    val showTitle: Boolean = true,
    val iconRgb: Int? = null,
) {
    internal val countOnly: Boolean get() = !showIcon && !showTitle

    init {
        require(listOfNotNull(countRgb, titleRgb, solidRgb, iconRgb).all { it in 0..MAX_RGB })
    }

    internal fun encode(): String? = if (this == DEFAULT) null else listOf(
        countRgb?.toString(16).orEmpty(),
        titleRgb?.toString(16).orEmpty(),
        solidRgb?.toString(16).orEmpty(),
        if (showIcon) "1" else "0",
        if (showTitle) "1" else "0",
    ).joinToString(",") + (iconRgb?.let { "," + it.toString(16) } ?: "")

    companion object {
        private const val MAX_RGB = 0xFFFFFF
        val DEFAULT = WidgetCustomization()

        // Null input is legacy/default. Invalid input is rejected so a malformed
        // pin cannot silently become a different, default-styled request.
        internal fun decode(encoded: String?): WidgetCustomization? {
            if (encoded == null) return DEFAULT
            val fields = encoded.split(',', limit = 7)
            if (fields.size !in 5..6 || fields.last().isEmpty()) return null
            val colors = (fields.take(3) + fields.drop(5)).map { field ->
                if (field.isEmpty()) null
                else {
                    if (field.length > 6 || field.any { it !in "0123456789abcdefABCDEF" }) return null
                    field.toInt(16)
                }
            }
            val showIcon = decodeFlag(fields[3]) ?: return null
            val showTitle = decodeFlag(fields[4]) ?: return null
            return WidgetCustomization(colors[0], colors[1], colors[2], showIcon, showTitle, colors.getOrNull(3))
        }

        private fun decodeFlag(value: String): Boolean? = when (value) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }
}
