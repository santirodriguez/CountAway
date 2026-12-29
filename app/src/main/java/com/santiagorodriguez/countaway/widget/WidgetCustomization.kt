package com.santiagorodriguez.countaway.widget

data class WidgetCustomization(
    val countRgb: Int? = null,
    val titleRgb: Int? = null,
    val solidRgb: Int? = null,
    val showIcon: Boolean = true,
    val showTitle: Boolean = true,
    val iconRgb: Int? = null,
    val opacity: Int = 100,
    val numbersOnly: Boolean = false,
) {
    internal val countOnly: Boolean get() = !showIcon && !showTitle

    internal val daysCountOnly: Boolean get() = numbersOnly || countOnly
    internal val backgroundAlpha: Int get() = (opacity * 255 + 50) / 100

    init {
        require(opacity in 0..100)
        require(listOfNotNull(countRgb, titleRgb, solidRgb, iconRgb).all { it in 0..MAX_RGB })
    }

    internal fun encode(): String? = if (this == DEFAULT) null else listOf(
        countRgb?.toString(16).orEmpty(),
        titleRgb?.toString(16).orEmpty(),
        solidRgb?.toString(16).orEmpty(),
        if (showIcon) "1" else "0",
        if (showTitle) "1" else "0",
    ).joinToString(",") + (iconRgb?.let { "," + it.toString(16) } ?: "") +
        if (opacity == 100 && !numbersOnly) "" else ":$opacity:" + if (numbersOnly) "1" else "0"

    companion object {
        private const val MAX_RGB = 0xFFFFFF
        val DEFAULT = WidgetCustomization()

        // Null input is legacy/default. Invalid input is rejected so a malformed
        // pin cannot silently become a different, default-styled request.
        internal fun decode(encoded: String?): WidgetCustomization? {
            if (encoded == null) return DEFAULT
            // Preserve the original five/six fields byte-for-byte for existing styles.
            val parts = encoded.split(':', limit = 4)
            if (parts.size != 1 && parts.size != 3) return null
            val opacity = if (parts.size == 1) 100 else {
                val raw = parts[1]
                if (raw.length !in 1..3 || raw.any { it !in '0'..'9' }) return null
                raw.toInt().takeIf { it <= 100 } ?: return null
            }
            val numbersOnly = if (parts.size == 1) false else decodeFlag(parts[2]) ?: return null
            val fields = parts[0].split(',', limit = 7)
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
            return WidgetCustomization(colors[0], colors[1], colors[2], showIcon, showTitle,
                colors.getOrNull(3), opacity, numbersOnly)
        }

        private fun decodeFlag(value: String): Boolean? = when (value) {
            "1" -> true
            "0" -> false
            else -> null
        }
    }
}
