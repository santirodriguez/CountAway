package com.santiagorodriguez.countaway.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.model.CountMode
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.model.EventType
import com.santiagorodriguez.countaway.model.EventIcon
import com.santiagorodriguez.countaway.ui.EventTimeText
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class TimeWidgetNativeInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val snapshot = CountdownTimeSnapshot(
        ZonedDateTime.of(2026, 10, 16, 12, 0, 0, 0, ZoneId.of("America/Argentina/Buenos_Aires")))
    private val event = CountdownEvent(
        id = "concert", title = "Extraordinarily long concert anniversary in Buenos Aires",
        date = LocalDate.of(2026, 10, 19), eventTime = LocalTime.of(19, 12, 5),
        eventZone = snapshot.zone, type = EventType.EVENT,
        createdAt = Instant.parse("2026-09-01T12:00:00Z"),
    )

    @Test fun newProviderIsIndependentOfTheOriginalOneByOne() {
        val providers = AppWidgetManager.getInstance(app).installedProviders
        val classic = providers.first { it.provider == ComponentName(app, CountdownWidgetProvider::class.java) }
        val timed = providers.first { it.provider == ComponentName(app, TimeWidgetProvider::class.java) }
        assertNotEquals(classic.provider, timed.provider)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            assertEquals(1, classic.targetCellWidth)
            assertEquals(1, classic.targetCellHeight)
            assertEquals(2, timed.targetCellWidth)
            assertEquals(1, timed.targetCellHeight)
        }
        assertEquals(ComponentName(app, TimeWidgetConfigActivity::class.java), timed.configure)
        assertTrue("Timed widget must allow narrower launcher resizing",
            timed.minResizeWidth < timed.minWidth)
        assertTrue("Timed widget must allow shorter launcher resizing",
            timed.minResizeHeight < timed.minHeight)
        val oneRowHintPx = (51 * app.resources.displayMetrics.density).roundToInt()
        assertTrue("Default minHeight must fit a one-row launcher cell",
            timed.minHeight <= oneRowHintPx)
        assertTrue("Minimum resize height must fit landscape one-row cells",
            timed.minResizeHeight <= (50 * app.resources.displayMetrics.density).roundToInt())
    }

    @Test fun nativeClockAndTitleFitCompactWideTallAndLargeHostSizes() = instrumentation.runOnMainSync {
        // Keep the native total-hours assertion independent of the calendar date on CI.
        val now = ZonedDateTime.now(snapshot.zone)
        val target = now.plusDays(7).withSecond(0).withNano(0)
        val liveEvent = event.copy(date = target.toLocalDate(), eventTime = target.toLocalTime())
        val liveSnapshot = CountdownTimeSnapshot(now)
        val legacyTarget = DateTimeFormatter.ofLocalizedDateTime(
            FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(Locale.US).format(target)
        val legacyTime = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
            .withLocale(Locale.US).format(target)
        assertTrue("Localized date/time must contain its localized time", legacyTarget.contains(legacyTime))
        val sizes = listOf(140 to 48, 150 to 50, 160 to 55, 240 to 55, 300 to 58, 160 to 90, 240 to 95, 180 to 120, 160 to 190,
            240 to 180, 280 to 210, 320 to 250)
        val fonts = listOf(1f, 1.3f, 2f)
        val themes = listOf(WidgetAppearance.DARK, WidgetAppearance.LIGHT)
        for ((width, height) in sizes) for (font in fonts) for (appearance in themes) {
            val context = fontContext(font)
            val expectedTarget = legacyTarget.replaceFirst(legacyTime, EventTimeText.time(context, target))
            val style = WidgetConfiguration(liveEvent.id, appearance, WidgetBackground.HORIZON)
            val remote = TimeWidgetRenderer.render(context, context, 1234, style,
                liveEvent, null, liveSnapshot, width, height, hashMapOf(), interactive = false)
            val root = remote.apply(context, FrameLayout(context)) as FrameLayout
            layout(root, context, width, height)
            val native = root.findViewById<Chronometer>(R.id.timeWidgetClock)
            assertEquals(View.VISIBLE, native.visibility)
            assertTrue("Clock failed to show native H:MM:SS", native.text.toString().contains(":"))
            assertTrue("More than 24 hours must use total hours: " + native.text,
                native.text.toString().substringBefore(":").toLongOrNull()?.let { it >= 24L } == true)
            val name = "native-" + width + "x" + height + "-font" +
                (font * 100).toInt() + "-" + appearance.storageKey
            val plan = TimeWidgetLayoutPlanner.plan(width, height, font)
            val density = context.resources.displayMetrics.density
            val card = root.findViewById<View>(R.id.timeWidgetContent)
            val brand = root.findViewById<ImageView>(R.id.timeWidgetBrandLogo)
            val compactIdentity = height < 110
            val eventIcon = root.findViewById<ImageView>(R.id.timeWidgetIcon)
            assertEquals(name + " event identity in short Time widget",
                if (compactIdentity) View.VISIBLE else View.GONE, eventIcon.visibility)
            assertEquals(name + " brand retained only in roomy Time layouts",
                if (compactIdentity) View.GONE else View.VISIBLE, brand.visibility)
            assertTrue(name + " missing active identity artwork",
                (if (compactIdentity) eventIcon else brand).let {
                    it.drawable != null && it.width > 0 && it.height > 0
                })
            assertEquals(name + " live indicator visibility",
                if (plan.showLiveIndicator) View.VISIBLE else View.GONE,
                root.findViewById<View>(R.id.timeWidgetLiveDot).visibility)
            assertEquals(name + " horizontal padding", (plan.horizontalPaddingDp * density).roundToInt(),
                card.paddingLeft)
            val baselinePaddingPx = (plan.verticalPaddingDp * density).roundToInt()
            val liftPx = if (width >= 200 && height in 70..109 && font >= 1.6f)
                (4 * density).roundToInt() else 0
            assertEquals(name + " upper padding", baselinePaddingPx - liftPx, card.paddingTop)
            assertEquals(name + " lower padding", baselinePaddingPx + liftPx, card.paddingBottom)
            assertEquals(name + " total vertical padding preserved", 2 * baselinePaddingPx,
                card.paddingTop + card.paddingBottom)
            val date = root.findViewById<TextView>(R.id.timeWidgetDate)
            assertEquals("target date", expectedTarget, date.text.toString())
            assertEquals(name + " date visibility",
                if (plan.showDate) View.VISIBLE else View.GONE, date.visibility)
            assertEquals(name + " no redundant live caption", View.GONE,
                root.findViewById<TextView>(R.id.timeWidgetCaption).visibility)
            assertEquals(name + " decorative accent visibility",
                if (plan.showAccent) View.VISIBLE else View.GONE,
                root.findViewById<View>(R.id.timeWidgetAccentLine).visibility)
            assertEquals(name + " more title lines when available",
                plan.titleLines, root.findViewById<TextView>(R.id.timeWidgetTitle).maxLines)
            val labelIds = buildList {
                add(R.id.timeWidgetTitle)
                add(R.id.timeWidgetClock)
                if (plan.showDate) add(R.id.timeWidgetDate)
            }
            val bounds = labelIds.map { id ->
                val tv = root.findViewById<TextView>(id)
                assertTrue(name + " lost a field: " + id, tv.visibility == View.VISIBLE && tv.height > 0)
                assertNotNull(name + " missing text layout", tv.layout)
                val rect = Rect()
                root.offsetDescendantRectToMyCoords(tv, rect.apply {
                    set(0, 0, tv.width, tv.height)
                })
                assertTrue(name + " outside card: " + tv.text + " " + rect,
                    rect.left >= 0 && rect.top >= 0 &&
                        rect.right <= root.width && rect.bottom <= root.height)
                rect
            }
            val nativeLayout = checkNotNull(native.layout)
            val ink = Rect()
            val digits = native.text.toString()
            native.paint.getTextBounds(digits, 0, digits.length, ink)
            ink.offset(native.compoundPaddingLeft + nativeLayout.getLineLeft(0).toInt(), native.baseline)
            assertTrue(name + " native digits clipped " + ink,
                Rect(0, 0, native.width, native.height).contains(ink))
            for (index in bounds.indices) for (other in index + 1 until bounds.size) {
                assertFalse(name + " overlapping " + index + "/" + other,
                    Rect.intersects(bounds[index], bounds[other]))
            }
            capture(root, name + ".png")
        }
    }

    @Test fun compactTimeShowsEventIconAndNineStylesWithoutLosingNativeSeconds() =
        instrumentation.runOnMainSync {
            val now = ZonedDateTime.now(snapshot.zone)
            val future = now.plusDays(5).withSecond(0).withNano(0)
            val eventWithIcon = event.copy(title = "Holiday countdown",
                icon = EventIcon.CAKE, date = future.toLocalDate(),
                eventTime = future.toLocalTime())
            val sizes = listOf(140 to 48, 150 to 50, 160 to 55, 240 to 55, 240 to 95)
            for (font in listOf(1f, 2f)) for ((width, height) in sizes) {
                val context = fontContext(font)
                val remote = TimeWidgetRenderer.render(context, context, 951,
                    WidgetConfiguration(eventWithIcon.id, WidgetAppearance.DARK, WidgetBackground.HORIZON),
                    eventWithIcon, null, CountdownTimeSnapshot(now), width, height,
                    hashMapOf(), interactive = false)
                val root = remote.apply(context, FrameLayout(context)) as FrameLayout
                layout(root, context, width, height)
                val name = "p3b-compact-" + width + "x" + height + "-font" +
                    (font * 100).toInt()
                val clock = root.findViewById<Chronometer>(R.id.timeWidgetClock)
                val icon = root.findViewById<ImageView>(R.id.timeWidgetIcon)
                val title = root.findViewById<TextView>(R.id.timeWidgetTitle)
                assertEquals(name + " native clock", View.VISIBLE, clock.visibility)
                assertTrue(name + " native clock missing seconds", clock.text.contains(":"))
                assertEquals(name + " event icon missing", View.VISIBLE, icon.visibility)
                assertNotNull(name + " event icon drawable missing", icon.drawable)
                assertEquals(name + " brand should not replace event", View.GONE,
                    root.findViewById<View>(R.id.timeWidgetBrandLogo).visibility)
                assertTrue(name + " title lost", title.visibility == View.VISIBLE && title.height > 0)
                for (element in listOf<View>(icon, title, clock)) {
                    val rect = Rect(0, 0, element.width, element.height)
                    root.offsetDescendantRectToMyCoords(element, rect)
                    assertTrue(name + " content outside host " + rect,
                        rect.left >= 0 && rect.top >= 0 &&
                            rect.right <= root.width && rect.bottom <= root.height)
                }
                capture(root, name + ".png")
            }

            val context = fontContext(1f)
            for (background in WidgetBackground.entries) {
                for (appearance in listOf(WidgetAppearance.DARK, WidgetAppearance.LIGHT)) {
                    val style = WidgetConfiguration(eventWithIcon.id, appearance, background)
                    val remote = TimeWidgetRenderer.render(context, context, 951, style,
                        eventWithIcon, null, CountdownTimeSnapshot(now), 160, 55,
                        hashMapOf(), interactive = false)
                    val root = remote.apply(context, FrameLayout(context)) as FrameLayout
                    layout(root, context, 160, 55)
                    assertEquals(View.VISIBLE,
                        root.findViewById<View>(R.id.timeWidgetClock).visibility)
                    assertEquals(View.VISIBLE,
                        root.findViewById<View>(R.id.timeWidgetIcon).visibility)
                    capture(root, "p3b-style-" + background.storageKey + "-" +
                        appearance.storageKey + ".png")
                }
            }
        }

    @Test fun expandedTimeDetailKeepsNativeClockAndSeparatesSavedTargetZone() =
        instrumentation.runOnMainSync {
            val now = ZonedDateTime.now(snapshot.zone)
            val madrid = ZoneId.of("Europe/Madrid")
            val target = now.withZoneSameInstant(madrid).plusDays(8)
                .withSecond(0).withNano(0)
            val timed = event.copy(title = "Madrid birthday celebration",
                date = target.toLocalDate(), eventTime = target.toLocalTime(),
                eventZone = madrid)
            for (scale in listOf(1f, 1.3f, 2f)) {
                val context = fontContext(scale)
                for ((width, height) in listOf(240 to 180, 280 to 210, 320 to 250)) {
                    val config = WidgetConfiguration(timed.id, WidgetAppearance.DARK,
                        WidgetBackground.HORIZON)
                    val remote = TimeWidgetRenderer.render(context, context, 3307, config,
                        timed, null, CountdownTimeSnapshot(now), width, height,
                        hashMapOf(), interactive = false)
                    val root = remote.apply(context, FrameLayout(context)) as FrameLayout
                    layout(root, context, width, height)
                    val plan = TimeWidgetLayoutPlanner.plan(width, height, scale)
                    val zone = root.findViewById<TextView>(R.id.timeWidgetZone)
                    val date = root.findViewById<TextView>(R.id.timeWidgetDate)
                    val clock = root.findViewById<Chronometer>(R.id.timeWidgetClock)
                    val name = "p3c-time-" + width + "x" + height + "-scale" +
                        (scale * 100).toInt()
                    assertEquals(name + " zone visibility",
                        if (plan.showZone) View.VISIBLE else View.GONE, zone.visibility)
                    assertEquals(name + " date visibility",
                        if (plan.showDate) View.VISIBLE else View.GONE, date.visibility)
                    assertEquals(name + " Chronometer still runs", View.VISIBLE, clock.visibility)
                    assertTrue(name + " native clock has hours/minutes/seconds",
                        clock.text.contains(":"))
                    if (plan.showZone) {
                        assertTrue(name + " missing Madrid", zone.text.contains("Madrid"))
                        assertTrue(name + " missing offset", zone.text.contains("UTC"))
                        assertFalse(name + " repeated zone in date",
                            date.text.contains("Europe/Madrid"))
                    }
                    for (view in listOf<View>(root.findViewById(R.id.timeWidgetTitle),
                            clock, date, zone)) {
                        if (view.visibility != View.VISIBLE) continue
                        val rect = Rect(0, 0, view.width, view.height)
                        root.offsetDescendantRectToMyCoords(view, rect)
                        assertTrue(name + " clipped view " + rect,
                            view.width > 0 && view.height > 0 && rect.left >= 0 &&
                                rect.top >= 0 && rect.right <= root.width &&
                                rect.bottom <= root.height)
                    }
                    capture(root, name + ".png")
                }
            }
        }

    @Test fun pickerNamesLeadWithDaysOrLiveHoursInAllLanguages() {
        for ((tag,days,hours) in listOf(
            Triple("en", "Days", "Live hours"),
            Triple("es", "Días", "Horas en vivo"),
            Triple("ca", "Dies", "Hores en directe"),
        )) {
            val localized = app.createConfigurationContext(
                Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })
            assertTrue(localized.getString(R.string.widget_name).startsWith(days))
            assertTrue(localized.getString(R.string.time_widget_name).startsWith(hours))
            assertNotEquals(localized.getString(R.string.widget_name),
                localized.getString(R.string.time_widget_name))
        }
    }

    @Test fun compactHorizonBackgroundKeepsTimerClearWithoutChangingClassicArt() {
        for (dark in listOf(false, true)) {
            val classic = WidgetBackgroundRenderer.render(app, WidgetBackground.HORIZON,
                dark, 240, 180)
            val timed = WidgetBackgroundRenderer.render(app, WidgetBackground.HORIZON,
                dark, 240, 180, hideHorizonDisc = true)
            val cx = (classic.width * (if (dark) 0.79f else 0.73f)).toInt()
            val cy = (classic.height * (if (dark) 0.63f else 0.72f)).toInt()
            assertNotEquals("Compact timed Horizon must not paint over the clock",
                classic.getPixel(cx, cy), timed.getPixel(cx, cy))
            val unrelated = WidgetBackgroundRenderer.render(app, WidgetBackground.MIST,
                dark, 240, 180)
            val unchanged = WidgetBackgroundRenderer.render(app, WidgetBackground.MIST,
                dark, 240, 180, hideHorizonDisc = true)
            assertEquals("Other styles must not change for the timed widget",
                unrelated.getPixel(cx, cy), unchanged.getPixel(cx, cy))
            classic.recycle()
            timed.recycle()
            unrelated.recycle()
            unchanged.recycle()
        }
    }

    @Test fun fourDigitNativeHoursFitAtTwoHundredPercentText() = instrumentation.runOnMainSync {
        val zone = ZoneId.of("America/Argentina/Buenos_Aires")
        val now = ZonedDateTime.now(zone)
        val future = now.plusDays(120)
        val targetEvent = event.copy(date = future.toLocalDate(),
            eventTime = future.toLocalTime().withSecond(0).withNano(0), eventZone = zone)
        val context = fontContext(2f)
        val configuration = WidgetConfiguration(targetEvent.id, WidgetAppearance.DARK, WidgetBackground.HORIZON)
        for ((width, height) in listOf(160 to 55, 240 to 55, 160 to 90, 160 to 190, 240 to 180, 280 to 210, 320 to 250)) {
            val views = TimeWidgetRenderer.render(context, context, 1234, configuration,
                targetEvent, null, CountdownTimeSnapshot(now), width, height,
                hashMapOf(), interactive = false)
            val root = views.apply(context, FrameLayout(context)) as FrameLayout
            layout(root, context, width, height)
            val clock = root.findViewById<Chronometer>(R.id.timeWidgetClock)
            assertEquals(View.VISIBLE, clock.visibility)
            val label = clock.text.toString()
            assertTrue("Expected four-digit accumulated hours: " + label,
                label.substringBefore(":").length >= 4)
            val ink = Rect()
            clock.paint.getTextBounds(label, 0, label.length, ink)
            ink.offset(clock.compoundPaddingLeft + checkNotNull(clock.layout).getLineLeft(0).toInt(),
                clock.baseline)
            assertTrue("Four-digit native counter clipped at " + width + "dp: " + ink,
                Rect(0, 0, clock.width, clock.height).contains(ink))
            assertTrue(root.findViewById<TextView>(R.id.timeWidgetTitle).height > 0)
            val date = root.findViewById<TextView>(R.id.timeWidgetDate)
            val showDate = TimeWidgetLayoutPlanner.plan(width, height, 2f).showDate
            assertEquals(if (showDate) View.VISIBLE else View.GONE, date.visibility)
            if (showDate) assertTrue(date.height > 0)
            capture(root, "native-four-digit-" + width + "x" + height + "-font200-dark.png")
        }
    }

    @Test fun historicalAndFutureCenturyCountsAlwaysExposeNumericDays() = instrumentation.runOnMainSync {
        val zone = ZoneId.of("America/Argentina/Buenos_Aires")
        val now = ZonedDateTime.now(zone)
        val cases = listOf(
            Triple("countup-1985", LocalDate.of(1985, 4, 3),
                com.santiagorodriguez.countaway.model.CountMode.COUNT_UP),
            Triple("countdown-1965", LocalDate.of(1965, 8, 15),
                com.santiagorodriguez.countaway.model.CountMode.COUNT_DOWN),
            Triple("future-2126", now.plusYears(100).toLocalDate(),
                com.santiagorodriguez.countaway.model.CountMode.COUNT_DOWN),
        )
        for ((tag, date, mode) in cases)
            for ((width, height) in listOf(160 to 55, 160 to 90, 180 to 120, 160 to 190, 240 to 180, 320 to 250))
                for (font in listOf(1f, 2f)) {
                    val context = fontContext(font)
                    val distant = event.copy(title = "Historical birthday and anniversary",
                        date = date, eventTime = LocalTime.of(9, 25), eventZone = zone, countMode = mode)
                    val views = TimeWidgetRenderer.render(context, context, 1234,
                        WidgetConfiguration(distant.id, WidgetAppearance.DARK, WidgetBackground.HORIZON),
                        distant, null, CountdownTimeSnapshot(now), width, height,
                        hashMapOf(), interactive = false)
                    val root = views.apply(context, FrameLayout(context)) as FrameLayout
                    layout(root, context, width, height)
                    val name = "$tag-$width" + "x$height-f" + (font * 100).toInt()
                    val days = root.findViewById<TextView>(R.id.timeWidgetLongDays)
                    val clock = root.findViewById<Chronometer>(R.id.timeWidgetClock)
                    assertEquals(name, View.VISIBLE, days.visibility)
                    assertTrue(name + " missing numeric days", days.text.toString().contains("day"))
                    assertEquals(name + " no generic fallback", View.GONE,
                        root.findViewById<View>(R.id.timeWidgetFallback).visibility)
                    val compactIdentity = height < 110
                    assertEquals(name + " compact event icon",
                        if (compactIdentity) View.VISIBLE else View.GONE,
                        root.findViewById<View>(R.id.timeWidgetIcon).visibility)
                    assertEquals(name + " branding retained on roomy widgets",
                        if (compactIdentity) View.GONE else View.VISIBLE,
                        root.findViewById<View>(R.id.timeWidgetBrandLogo).visibility)
                    val visible = height >= 115 && (font < 1.6f || height >= 175)
                    assertEquals(name + " native short clock",
                        if (visible) View.VISIBLE else View.GONE, clock.visibility)
                    if (visible) {
                        assertEquals(mode == com.santiagorodriguez.countaway.model.CountMode.COUNT_DOWN,
                            clock.isCountDown)
                        assertTrue(name + " missing native seconds", clock.text.contains(":"))
                    }
                    for (v in listOf(days, root.findViewById<TextView>(R.id.timeWidgetTitle))) {
                        val rect = Rect(0, 0, v.width, v.height)
                        root.offsetDescendantRectToMyCoords(v, rect)
                        assertTrue(name + " truncated field bounds " + rect,
                            rect.left >= 0 && rect.top >= 0 &&
                                rect.right <= root.width && rect.bottom <= root.height)
                    }
                    capture(root, "long-range-" + name + ".png")
                }
    }

    @Test fun placeholderShowsNeutralEventIconAndHidesBrandArt() = instrumentation.runOnMainSync {
        val remote = TimeWidgetRenderer.render(app, app, 1234,
            null, null, null, snapshot, 240, 180, hashMapOf(), interactive = false)
        val root = remote.apply(app, FrameLayout(app)) as FrameLayout
        layout(root, app, 240, 180)
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.timeWidgetIcon).visibility)
        assertEquals(View.GONE, root.findViewById<View>(R.id.timeWidgetBrandLogo).visibility)
        assertEquals(View.GONE, root.findViewById<View>(R.id.timeWidgetClock).visibility)
    }

    @Test fun selectableTimeFormatsKeepTheirEssentialRowsAtTwoHundredPercent() =
        instrumentation.runOnMainSync {
            val now = ZonedDateTime.now(snapshot.zone)
            val target = now.plusHours(77).plusMinutes(42)
            val trip = event.copy(title = "Trip", date = target.toLocalDate(),
                eventTime = target.toLocalTime(), icon = EventIcon.AIRPLANE, countMode = CountMode.COUNT_DOWN)
            val failures = mutableListOf<String>()
            for (format in TimeWidgetFormat.selectable) {
                for (scale in listOf(1f, 2f)) {
                    val context = fontContext(scale)
                    for ((width, height) in listOf(140 to 48, 150 to 50, 160 to 75, 280 to 210)) {
                        val configuration = WidgetConfiguration(trip.id, WidgetAppearance.DARK,
                            WidgetBackground.HORIZON, timeFormat = format)
                        val reference = if (format == TimeWidgetFormat.FULL_COUNTER)
                            ZonedDateTime.of(2032, 11, 28, 17, 37, 0, 0, snapshot.zone) else now
                        val formatTarget = reference.plusHours(77).plusMinutes(42)
                        val item = trip.copy(date = formatTarget.toLocalDate(), eventTime = formatTarget.toLocalTime())
                        val rendered = TimeWidgetRenderer.render(context, context, 1234,
                            configuration, item, null, CountdownTimeSnapshot(reference), width, height,
                            hashMapOf(), interactive = false)
                        val root = rendered.apply(context, FrameLayout(context)) as FrameLayout
                        layout(root, context, width, height)
                        val static = format != TimeWidgetFormat.HOURS
                        val valueId = if (static) R.id.timeWidgetLongDays else R.id.timeWidgetClock
                        val title = root.findViewById<TextView>(R.id.timeWidgetTitle)
                        val value = root.findViewById<TextView>(valueId)
                        val date = root.findViewById<TextView>(R.id.timeWidgetDate)
                        val name = "format-${format.key}-${width}x${height}-f${(scale * 100).toInt()}"
                        capture(root, "$name.png")
                        try {
                            assertEquals("Trip", title.text.toString())
                            assertEquals(View.VISIBLE, root.findViewById<View>(R.id.timeWidgetIcon).visibility)
                            assertEquals(if (scale == 1f && width >= 144) View.VISIBLE else View.GONE,
                                root.findViewById<View>(R.id.timeWidgetMark).visibility)
                            assertEquals(if (static) View.GONE else View.VISIBLE,
                                root.findViewById<View>(R.id.timeWidgetClock).visibility)
                            if (height == 75) {
                                assertTrue("$name reading is smaller than the date: ${value.textSize} px",
                                    value.textSize >= date.textSize)
                            }
                            val essentialFields = mutableListOf(title, value, date)
                            val expectedDate = if (TimeWidgetLayoutPlanner.plan(width, height, scale).showDate) {
                                EventTimeText.dateTime(context, formatTarget)
                            } else formatTarget.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(Locale.US))
                            assertEquals("Event · $expectedDate", date.text.toString())
                            assertEquals(static, date.contentDescription.contains("Last calculated"))
                            assertEquals(View.GONE, root.findViewById<View>(R.id.timeWidgetDetailHint).visibility)
                            when (format) {
                                TimeWidgetFormat.DAYS_HOURS -> {
                                    assertTrue(value.text.startsWith("≈"))
                                }
                                TimeWidgetFormat.HOURS -> {
                                    assertTrue(value.text.contains(":"))
                                }
                                TimeWidgetFormat.FULL_COUNTER -> {
                                    assertTrue(value.text.startsWith("↓ ≈ 3d"))
                                    val subday = root.findViewById<TextView>(R.id.timeWidgetSubday)
                                    if (height >= 210) {
                                        assertEquals(View.VISIBLE, subday.visibility)
                                        assertTrue(subday.text.toString().contains("5 h 42 min"))
                                        essentialFields += subday
                                    } else {
                                        assertTrue(value.text.toString().contains("5 h 42 min"))
                                    }
                                }
                                TimeWidgetFormat.LEGACY -> error("Classic is not a new format")
                            }
                            for (field in essentialFields) {
                                val textLayout = requireNotNull(field.layout)
                                val box = Rect(0, 0, field.width, field.height)
                                root.offsetDescendantRectToMyCoords(field, box)
                                assertEquals(name, View.VISIBLE, field.visibility)
                                assertTrue("$name clipped ${field.text}: $box",
                                    box.top >= 0 && box.bottom <= root.height && box.height() > 0)
                                assertTrue("$name clips ${field.text}: " +
                                    "line=${textLayout.getLineWidth(0)}×${textLayout.height}, " +
                                    "view=${field.width}×${field.height}, ellipsis=${textLayout.getEllipsisCount(0)}",
                                    textLayout.getEllipsisCount(0) == 0 &&
                                        textLayout.getLineWidth(0) <= field.width &&
                                        textLayout.height <= field.height)
                            }
                        } catch (failure: AssertionError) {
                            failures += "$name: ${failure.message}"
                        }
                    }
                }
            }
            assertTrue(failures.joinToString("\n"), failures.isEmpty())
        }

    @Test fun fullCounterUsesStampedMinutesForNearAndDistantEvents() =
        instrumentation.runOnMainSync {
            val now = ZonedDateTime.of(2026, 2, 14, 15, 21, 44, 0, snapshot.zone)
            val context = fontContext(2f)
            val configuration = WidgetConfiguration(event.id, WidgetAppearance.DARK,
                WidgetBackground.HORIZON, timeFormat = TimeWidgetFormat.FULL_COUNTER)
            for ((tag, target, expected) in listOf(
                Triple("near", now.plusMinutes(42).plusSeconds(8), "↓ ≈ 42 min"),
                Triple("under-minute", now.plusSeconds(8), "↓ Under 1 min"),
                Triple("historical", now.minusYears(123).minusMonths(2).minusDays(5).minusHours(7),
                    "↑ ≈ 123y 2mo 5d · 7 h 0 min"),
            )) {
                val item = event.copy(title = "Trip", date = target.toLocalDate(),
                    eventTime = target.toLocalTime(), eventZone = target.zone)
                val remote = TimeWidgetRenderer.render(context, context, 42, configuration,
                    item, null, CountdownTimeSnapshot(now), 140, 48, hashMapOf(), interactive = false)
                val root = remote.apply(context, FrameLayout(context)) as FrameLayout
                layout(root, context, 140, 48)
                val value = root.findViewById<TextView>(R.id.timeWidgetLongDays)
                val date = root.findViewById<TextView>(R.id.timeWidgetDate)
                capture(root, "format-full-counter-$tag-140x48-f200.png")
                assertEquals(expected, value.text.toString())
                val expectedDate = target.format(
                    DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(Locale.US))
                assertEquals("Event · $expectedDate", date.text.toString())
                assertTrue(date.contentDescription.contains(EventTimeText.dateTime(context, now)))
                for (field in listOf(value, date)) {
                    val rect = Rect(0, 0, field.width, field.height)
                    root.offsetDescendantRectToMyCoords(field, rect)
                    val line = requireNotNull(field.layout)
                    assertTrue("$tag clipped ${field.text}",
                        line.getEllipsisCount(0) == 0 && line.getLineWidth(0) <= field.width &&
                            line.height <= field.height && rect.bottom <= root.height)
                }
            }
        }

    @Test fun onlyHoursShowsAShortCountUpWithoutAnExplanatoryFooter() =
        instrumentation.runOnMainSync {
            val now = ZonedDateTime.now(snapshot.zone)
            val start = now.minusMinutes(5)
            val item = event.copy(date = start.toLocalDate(), eventTime = start.toLocalTime(),
                eventZone = start.zone, countMode = CountMode.COUNT_UP)
            val context = fontContext(2f)
            val configuration = WidgetConfiguration(item.id, WidgetAppearance.DARK,
                WidgetBackground.HORIZON, timeFormat = TimeWidgetFormat.HOURS)
            val remote = TimeWidgetRenderer.render(context, context, 42, configuration,
                item, null, CountdownTimeSnapshot(now), 140, 48, hashMapOf(), interactive = false)
            val root = remote.apply(context, FrameLayout(context)) as FrameLayout
            layout(root, context, 140, 48)
            val clock = root.findViewById<Chronometer>(R.id.timeWidgetClock)
            assertEquals(View.VISIBLE, clock.visibility)
            assertFalse(clock.isCountDown)
            assertTrue(clock.text.toString().matches(Regex("[0-9]{2}:[0-9]{2}")))
            assertEquals(View.GONE, root.findViewById<View>(R.id.timeWidgetDetailHint).visibility)
            assertEquals(View.GONE, root.findViewById<View>(R.id.timeWidgetLongDays).visibility)
            val date = root.findViewById<TextView>(R.id.timeWidgetDate)
            val expectedDate = start.format(
                DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(Locale.US))
            assertEquals("From $expectedDate", date.text.toString())
            assertFalse(date.contentDescription.contains("Last calculated"))
            capture(root, "format-hours-short-count-up-140x48-f200.png")
        }

    @Test fun reapplyingClassicTimeClearsThePreviousFullCounterPresentation() =
        instrumentation.runOnMainSync {
            val now = ZonedDateTime.now(snapshot.zone)
            val start = now.minusYears(5).minusHours(3)
            val item = event.copy(date = start.toLocalDate(), eventTime = start.toLocalTime(),
                eventZone = start.zone, countMode = CountMode.COUNT_UP)
            val context = fontContext(1f)
            fun render(format: TimeWidgetFormat) = TimeWidgetRenderer.render(context, context, 42,
                WidgetConfiguration(item.id, WidgetAppearance.DARK, timeFormat = format), item,
                null, CountdownTimeSnapshot(now), 280, 210, hashMapOf(), interactive = false)
            val root = render(TimeWidgetFormat.FULL_COUNTER).apply(context, FrameLayout(context))
            val value = root.findViewById<TextView>(R.id.timeWidgetLongDays)
            val date = root.findViewById<TextView>(R.id.timeWidgetDate)
            val subday = root.findViewById<TextView>(R.id.timeWidgetSubday)
            assertEquals(1, date.maxLines)
            assertNotNull(value.contentDescription)
            assertTrue(date.contentDescription.contains("Last calculated"))
            assertEquals(View.VISIBLE, subday.visibility)
            render(TimeWidgetFormat.LEGACY).reapply(context, root)
            layout(root, context, 280, 210)
            assertEquals(2, date.maxLines)
            assertNull(value.contentDescription)
            assertNull(date.contentDescription)
            assertEquals(View.GONE, subday.visibility)
            assertEquals(View.VISIBLE, value.visibility)
        }

    private fun fontContext(scale: Float): Context = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply { fontScale = scale; setLocale(Locale.US) })

    private fun layout(root: View, context: Context, widthDp: Int, heightDp: Int) {
        val density = context.resources.displayMetrics.density
        val width = (widthDp * density).roundToInt()
        val height = (heightDp * density).roundToInt()
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, width, height)
    }

    private fun capture(root: View, name: String) {
        val file = File(app.filesDir, "layout-evidence/time-widget/" + name)
        file.parentFile?.mkdirs()
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        try {
            root.draw(Canvas(bitmap))
            file.outputStream().use { stream ->
                assertTrue("Cannot save native widget screenshot", bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
            }
        } finally {
            bitmap.recycle()
        }
    }
}
