package com.santiagorodriguez.countaway.model

enum class RepeatUnit(val limit: Int) {
    DAYS(365), WEEKS(52), MONTHS(12), YEARS(10)
}

/** Only canonical rules can be constructed. Keep legacy keys and revision names stable. */
class RepeatRule private constructor(
    val unit: RepeatUnit?,
    val interval: Int,
    val storageKey: String,
) {
    val isCustom: Boolean get() = ':' in storageKey
    val name: String get() = storageKey.uppercase()

    override fun equals(other: Any?): Boolean = other is RepeatRule && storageKey == other.storageKey
    override fun hashCode(): Int = storageKey.hashCode()
    override fun toString(): String = name

    companion object {
        val NONE = RepeatRule(null, 0, "none")
        val WEEKLY = RepeatRule(RepeatUnit.WEEKS, 1, "weekly")
        val MONTHLY = RepeatRule(RepeatUnit.MONTHS, 1, "monthly")
        val YEARLY = RepeatRule(RepeatUnit.YEARS, 1, "yearly")
        val entries = listOf(NONE, WEEKLY, MONTHLY, YEARLY)

        fun every(interval: Int, unit: RepeatUnit): RepeatRule {
            require(interval in 1..unit.limit)
            if (interval == 1) when (unit) {
                RepeatUnit.WEEKS -> return WEEKLY
                RepeatUnit.MONTHS -> return MONTHLY
                RepeatUnit.YEARS -> return YEARLY
                RepeatUnit.DAYS -> Unit
            }
            // A week is seven local calendar days, never a fixed number of seconds.
            if (unit == RepeatUnit.DAYS && interval % 7 == 0) return every(interval / 7, RepeatUnit.WEEKS)
            if (unit == RepeatUnit.MONTHS && interval == 12) return YEARLY
            return RepeatRule(unit, interval, "${unit.name.lowercase()}:$interval")
        }

        fun fromStorageKey(value: String): RepeatRule? {
            entries.firstOrNull { it.storageKey == value }?.let { return it }
            val unit = RepeatUnit.entries.firstOrNull { it.name.lowercase() == value.substringBefore(':') }
                ?: return null
            val interval = value.substringAfter(':').toIntOrNull() ?: return null
            if (interval !in 1..unit.limit) return null
            return every(interval, unit).takeIf { it.storageKey == value }
        }
    }
}
