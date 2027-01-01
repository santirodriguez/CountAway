package com.santiagorodriguez.countaway.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.backup.AutoBackupScheduler
import com.santiagorodriguez.countaway.countdown.CountdownEventOrder
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.countdown.CountdownTimeSnapshot
import com.santiagorodriguez.countaway.data.CountdownDataProblem
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.data.EventTransport
import com.santiagorodriguez.countaway.model.CountdownEvent
import com.santiagorodriguez.countaway.notification.ArrivalNotificationScheduler
import com.santiagorodriguez.countaway.notification.ArrivalNotifier
import com.santiagorodriguez.countaway.widget.CountdownWidgetProvider
import com.santiagorodriguez.countaway.widget.TimeWidgetProvider
import com.santiagorodriguez.countaway.widget.WidgetPinSetupActivity
import com.santiagorodriguez.countaway.widget.WidgetUpdateScheduler
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import java.time.LocalDate

class MainActivity : BaseActivity() {
    private lateinit var repository: CountdownRepository
    private lateinit var adapter: CountdownEventAdapter
    private lateinit var eventActions: HomeEventActions
    private lateinit var countdownList: HomeEventList
    private lateinit var emptyState: View
    private lateinit var emptyStateIcon: View
    private lateinit var emptyTitle: TextView
    private lateinit var emptyDescription: TextView
    private lateinit var addCountdownButton: Button
    private lateinit var languageButton: Button
    private lateinit var languageChooser: LanguageChooser
    private lateinit var renderedLanguage: String
    private var restoreLanguageFocus = false
    private var restoreLanguageAccessibilityFocus = false
    private lateinit var temporalInvalidationController: TemporalInvalidationController
    private var loadGeneration = 0
    private var detachedListAnchor: HomeListAnchor? = null
    private lateinit var searchInput: EditText
    private var searching = false
    private var searchTokens = emptyList<String>()
    private var homeAnchor: HomeListAnchor? = null
    private var searchBack: OnBackInvokedCallback? = null
    private var searchFeedback = false
    private var homeEvents: List<CountdownEvent>? = null
    private var document = com.santiagorodriguez.countaway.model.CountdownDocument(emptyList())
    private var filterId: String? = null
    private var archive = false
    private var archiveReturnQuery: String? = null
    private lateinit var calendar: HomeCalendar
    private var monthly = false
    private var listReturn: HomeListAnchor? = null
    private lateinit var filterButton: ImageButton
    private lateinit var scope: Button
    private var homeDate: LocalDate? = null

    private data class HomeListAnchor(val eventId: String?, val position: Int, val offset: Int)
    private val clockHandler = Handler(Looper.getMainLooper())
    private var clockVisible = false
    private val clockTick = object : Runnable {
        override fun run() {
            if (!clockVisible || isFinishing || isDestroyed) return
            if (adapter.hasTimedEvents()) {
                adapter.tickVisible(countdownList, CountdownTime.snapshot().now)
                clockHandler.postDelayed(this, 1_000L)
            }
        }
    }

    private fun scheduleClockTick() {
        clockHandler.removeCallbacks(clockTick)
        if (clockVisible && adapter.hasTimedEvents()) {
            clockHandler.postDelayed(clockTick, 1_000L)
        }
    }

    private var compactHome = false
    private var wideHome = false
    private var inlineLogo = false
    private var unifiedHome = false
    private val addLabelSize by lazy { addCountdownButton.textSize }
    private val addPadding by lazy {
        with(addCountdownButton) { android.graphics.Rect(paddingLeft, paddingTop, paddingRight, paddingBottom) }
    }

    private fun updateHomeSpacing(populated: Boolean) {
        val root = findViewById<LinearLayout>(R.id.mainRoot)
        val density = resources.displayMetrics.density
        fun dp(value: Int) = Math.round(value * density)
        val height = root.height.takeIf { it > 0 } ?: dp(resources.configuration.screenHeightDp)
        val innerWidth = root.width - root.paddingLeft - root.paddingRight
        // Leave room for both 104dp action groups, a 206dp wordmark and two 12dp gaps.
        // Empty, filtered and populated lists need the same usable viewport.
        val wide = height < dp(480) && innerWidth >= dp(438)
        // 208dp tools + 176dp logo + 56dp Add + 48dp gaps + 200dp navigation.
        val unified = wide && !searching && !archive && innerWidth >= dp(688)
        val shareActions = wide && !unified && !searching && (!monthly || archive)
        val compact = wide || (populated && height < dp(640) && !searching && !monthly && !archive)
        if (compact == compactHome && wide == wideHome && shareActions == inlineLogo && unified == unifiedHome) return
        compactHome = compact
        inlineLogo = shareActions
        val row = findViewById<LinearLayout>(R.id.homeNavigationRow)
        val logo = findViewById<View>(R.id.homeBrandLogo)
        if (wide != wideHome || unified != unifiedHome) {
            val actions = findViewById<LinearLayout>(R.id.homeActions)
            val button = addCountdownButton
            (button.parent as LinearLayout).removeView(button)
            if (unified != unifiedHome) {
                // Move the existing views so focus order, listeners and the active marker
                // use the same controls across resize, search and rotation.
                val spacer = findViewById<View>(R.id.homeActionSpacer)
                spacer.visibility = if (unified) View.GONE else View.INVISIBLE
                (logo.parent as LinearLayout).removeView(logo)
                (row.parent as LinearLayout).removeView(row)
                if (unified) {
                    val index = actions.indexOfChild(spacer)
                    actions.addView(logo, index, LinearLayout.LayoutParams(dp(176), dp(66)).apply {
                        marginStart = dp(12)
                        marginEnd = dp(12)
                    })
                    actions.addView(row, index + 1, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        marginEnd = dp(12)
                    })
                } else {
                    val index = root.indexOfChild(findViewById<View>(R.id.homeSearchRow)) + 1
                    root.addView(logo, index, LinearLayout.LayoutParams(dp(206), dp(120)).apply {
                        gravity = android.view.Gravity.CENTER_HORIZONTAL
                    })
                    root.addView(row, index + 1, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                    ))
                }
                val padding = addPadding
                val labelSize = addLabelSize
                val label = getString(R.string.action_add_countdown)
                button.text = if (unified) "+" else label
                button.contentDescription = if (unified) label else null
                button.tooltipText = if (unified) label else null
                button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, if (unified) dp(28).toFloat() else labelSize)
                if (unified) button.setPadding(0, 0, 0, 0)
                else button.setPadding(padding.left, padding.top, padding.right, padding.bottom)
            }
            wideHome = wide
            unifiedHome = unified
            button.minHeight = dp(if (wide) 48 else 52)
            when {
                unified -> actions.addView(button, LinearLayout.LayoutParams(dp(56), dp(48)).apply {
                    marginStart = dp(12)
                })
                wide -> row.addView(button, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f).apply {
                    marginStart = dp(12)
                })
                else -> root.addView(button, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ))
            }
            val pad = dp(if (searchFeedback || wide) 12 else 28)
            findViewById<View>(R.id.emptyContent).setPadding(pad, pad, pad, pad)
        }
        fun top(view: View, margin: Int, heightDp: Int? = null) {
            val params = view.layoutParams as LinearLayout.LayoutParams
            if (heightDp != null) params.height = dp(heightDp)
            params.topMargin = dp(margin)
            view.layoutParams = params
        }
        top(logo, when {
            shareActions -> -48
            compact -> 0
            else -> 4
        }, when {
            unified -> 66
            shareActions -> 48
            else -> 120
        })
        top(row, if (unified || (compact && !wide)) 0 else 4)
        top(addCountdownButton, when {
            wide -> 0
            compact -> 6
            else -> 12
        })
        root.requestApplyInsets()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        InsetUtils.applySystemBarPadding(findViewById(R.id.mainRoot)) {
            if (compactHome) (8 * resources.displayMetrics.density + 0.5f).toInt() else 0
        }

        repository = CountdownRepository(this)
        eventActions = HomeEventActions(this,
            lastNonConfigurationInstance as? HomeEventActions.Session ?: HomeEventActions.Session(),
            ::openEditor, ::openWidgetPinSetup,
        ) { rebuildRows ->
            if (rebuildRows) detachHomeRows()
            refreshTemporalState(CountdownTime.snapshot())
        }
        adapter = CountdownEventAdapter(this, ::openWidgetPinSetup, ::openEditor, eventActions::show)
        countdownList = findViewById(R.id.countdownList)
        emptyState = findViewById(R.id.emptyState)
        emptyStateIcon = findViewById(R.id.emptyStateIcon)
        emptyTitle = findViewById(R.id.emptyTitle)
        emptyDescription = findViewById(R.id.emptyDescription)
        addCountdownButton = findViewById(R.id.addCountdownButton)
        languageButton = findViewById(R.id.languageButton)
        languageChooser = LanguageChooser(this, languageButton)
        renderedLanguage = LanguageManager.currentLanguageTag(this)
        restoreLanguageFocus = savedInstanceState?.getBoolean(STATE_LANGUAGE_FOCUS) ?: false
        restoreLanguageAccessibilityFocus = savedInstanceState?.getBoolean(STATE_LANGUAGE_ACCESSIBILITY_FOCUS) ?: false
        temporalInvalidationController = TemporalInvalidationController(this, ::refreshTemporalState)

        countdownList.adapter = adapter
        countdownList.emptyView = emptyState
        countdownList.setOnItemClickListener { _, _, position, _ -> openEditor(adapter.getItem(position)) }
        countdownList.setOnItemLongClickListener { _, _, position, _ ->
            openWidgetPinSetup(adapter.getItem(position))
            true
        }

        calendar = HomeCalendar(findViewById(R.id.monthAgenda), savedInstanceState, ::openEditor, ::openWidgetPinSetup)
        monthly = savedInstanceState?.getBoolean("monthly") == true
        if (savedInstanceState?.containsKey("list_index") == true) {
            listReturn = HomeListAnchor(savedInstanceState.getString("list_id"),
                savedInstanceState.getInt("list_index"), savedInstanceState.getInt("list_top"))
        }
        findViewById<ImageButton>(R.id.viewCalendar).setOnClickListener { switchView(true) }
        findViewById<ImageButton>(R.id.viewList).setOnClickListener { switchView(false) }
        val root = findViewById<View>(R.id.mainRoot)
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateHomeSpacing(!homeEvents.isNullOrEmpty())
        }
        val navigation = findViewById<View>(R.id.homeNavigation)
        navigation.clipToOutline = true
        navigation.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) moveMarker(false)
        }
        renderViewMode(false)
        findViewById<ImageButton>(R.id.homeWidgets).setOnClickListener { showWidgetChoices() }
        addCountdownButton.setOnClickListener {
            val create = Intent(this, EditorActivity::class.java)
            if (monthly && !archive) create.putExtra(EditorActivity.EXTRA_INITIAL_DATE, calendar.date.toString())
            if (!archive && homeEvents != null) document.tags.firstOrNull { it.id == filterId }?.let {
                create.putExtra(EditorActivity.EXTRA_INITIAL_TAG, it.id)
            }
            startActivity(create)
        }
        filterId = savedInstanceState?.getString("filter_id")
        archive = savedInstanceState?.getBoolean("archive") == true
        archiveReturnQuery = savedInstanceState?.getString("archive_return_query")
        filterButton = findViewById(R.id.homeFilter)
        scope = findViewById(R.id.homeScope)
        adapter.onSectionsChanged = ::refreshScopeTitle
        countdownList.setOnScrollListener(object : android.widget.AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: android.widget.AbsListView, state: Int) = Unit
            override fun onScroll(view: android.widget.AbsListView, first: Int, count: Int, total: Int) {
                refreshScopeTitle()
            }
        })
        filterButton.isEnabled = false
        filterButton.setOnClickListener {
            TagDialogs(this, document) { refreshTemporalState(CountdownTime.snapshot()) }.filters(filterId, archive, ::selectScope)
        }
        findViewById<View>(R.id.themeButton).tooltipText = getString(R.string.widget_appearance_label)
        for (id in intArrayOf(R.id.homeSearchButton, R.id.aboutButton)) {
            findViewById<View>(id).apply { tooltipText = contentDescription }
        }
        setupSearch(savedInstanceState)
        findViewById<View>(R.id.themeButton).setOnClickListener { showThemePicker() }
        findViewById<View>(R.id.aboutButton).setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
    }

    override fun onRetainNonConfigurationInstance(): Any = eventActions.session

    override fun onResume() {
        super.onResume()
        clockVisible = true
        if (LanguageManager.currentLanguageTag(this) != renderedLanguage) {
            recreate()
            return
        }
        runCatching { AutoBackupScheduler.ensureScheduled(applicationContext) }
        val snapshot = CountdownTime.snapshot()
        temporalInvalidationController.start(snapshot)
        refreshTemporalState(snapshot)
        eventActions.resume()
        languageChooser.render()
        renderThemeButton()
        if (restoreLanguageFocus || restoreLanguageAccessibilityFocus) {
            languageButton.requestFocus()
            if (restoreLanguageAccessibilityFocus) {
                languageButton.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
            }
            restoreLanguageFocus = false
            restoreLanguageAccessibilityFocus = false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        calendar.save(outState)
        outState.putBoolean("monthly", monthly)
        (listReturn ?: listAnchor()).let {
            outState.putString("list_id", it.eventId)
            outState.putInt("list_index", it.position)
            outState.putInt("list_top", it.offset)
        }
        outState.putString("filter_id", filterId)
        outState.putBoolean("archive", archive)
        outState.putString("archive_return_query", archiveReturnQuery)
        outState.putBoolean(STATE_SEARCH_OPEN, searching)
        if (searching) outState.putString(STATE_SEARCH_QUERY, searchInput.text.toString())
        homeAnchor?.let {
            outState.putString(STATE_SEARCH_ANCHOR_ID, it.eventId)
            outState.putInt(STATE_SEARCH_ANCHOR_POSITION, it.position)
            outState.putInt(STATE_SEARCH_ANCHOR_OFFSET, it.offset)
        }
        outState.putBoolean(STATE_LANGUAGE_FOCUS, languageButton.hasFocus())
        outState.putBoolean(STATE_LANGUAGE_ACCESSIBILITY_FOCUS, languageButton.isAccessibilityFocused)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        clockVisible = false
        clockHandler.removeCallbacks(clockTick)
        eventActions.pause()
        temporalInvalidationController.stop()
        loadGeneration += 1
        super.onPause()
    }

    override fun onDestroy() {
        unregisterSearchBack()
        eventActions.close()
        languageChooser.dismiss()
        super.onDestroy()
    }

    private fun refreshTemporalState(snapshot: CountdownTimeSnapshot) {
        val generation = ++loadGeneration
        if (homeEvents == null || detachedListAnchor != null) {
            setAddEnabled(false)
            countdownList.isEnabled = false
        }
        val context = applicationContext

        CountdownIo.submit(
            task = {
                val result = repository.loadResult()
                if (result is CountdownLoadResult.Success) {
                    ArrivalNotifier.reconcileVisibleNotifications(context, result.events, snapshot)
                }
                result
            },
            onComplete = { result ->
                if (generation != loadGeneration || isFinishing || isDestroyed) return@submit
                renderData(
                    result.getOrElse { CountdownLoadResult.Failure(CountdownDataProblem.CORRUPT) },
                    snapshot.today,
                )
            },
        )

        CountdownIo.execute {
            runCatching { CountdownWidgetProvider.updateAllWidgets(context, snapshot) }
            runCatching { TimeWidgetProvider.updateAllWidgets(context, snapshot) }
            runCatching { com.santiagorodriguez.countaway.widget.UpcomingProvider.refresh(context, snapshot) }
            runCatching { WidgetUpdateScheduler.ensureScheduled(context, snapshot) }
            runCatching { ArrivalNotificationScheduler.ensureScheduled(context, snapshot) }
        }
    }

    private fun listAnchor(): HomeListAnchor {
        val position = countdownList.firstVisiblePosition
        val top = countdownList.getChildAt(0)?.top ?: countdownList.paddingTop
        val eventId = if (position in 0 until adapter.count) adapter.getItem(position).id else null
        return HomeListAnchor(eventId, position, top - countdownList.paddingTop)
    }

    private fun setupSearch(state: Bundle?) {
        searchInput = findViewById(R.id.homeSearchInput)
        searching = state?.getBoolean(STATE_SEARCH_OPEN) == true
        if (searching) {
            searchInput.setText(state?.getString(STATE_SEARCH_QUERY).orEmpty())
            searchInput.setSelection(searchInput.length())
            searchTokens = HomeEventSearch.tokens(searchInput.text.toString())
            if (state?.containsKey(STATE_SEARCH_ANCHOR_POSITION) == true) {
                homeAnchor = HomeListAnchor(state.getString(STATE_SEARCH_ANCHOR_ID),
                    state.getInt(STATE_SEARCH_ANCHOR_POSITION), state.getInt(STATE_SEARCH_ANCHOR_OFFSET))
            }
        }
        findViewById<View>(R.id.homeSearchButton).setOnClickListener {
            homeAnchor = listReturn ?: listAnchor()
            searching = true
            showSearchState()
            searchInput.requestFocus()
            searchInput.post {
                if (searching && searchInput.hasFocus()) {
                    getSystemService(InputMethodManager::class.java)
                        .showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
                }
            }
        }
        findViewById<View>(R.id.homeSearchClose).setOnClickListener { handleHomeBack() }
        findViewById<View>(R.id.homeSearchClear).setOnClickListener {
            searchInput.text.clear()
            searchInput.requestFocus()
            getSystemService(InputMethodManager::class.java).showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        }
        searchInput.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) return@setOnEditorActionListener false
            hideSearchKeyboard()
            true
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable?) {
                if (!searching) return
                findViewById<View>(R.id.homeSearchClear).visibility = if (text.isNullOrEmpty()) View.INVISIBLE else View.VISIBLE
                val tokens = HomeEventSearch.tokens(text.toString())
                if (searchTokens == tokens) return
                searchTokens = tokens
                listReturn = null
                if (showHomeResults() && adapter.count > 0) countdownList.setSelectionFromTop(0, 0)
            }
        })
        showSearchState()
    }

    private fun showSearchState() {
        updateHomeSpacing(!homeEvents.isNullOrEmpty())
        findViewById<View>(R.id.homeActions).visibility = if (searching) View.GONE else View.VISIBLE
        findViewById<View>(R.id.homeBrandLogo).visibility = if (searching || (monthly && !archive)) View.GONE else View.VISIBLE
        findViewById<View>(R.id.homeSearchRow).visibility = if (searching) View.VISIBLE else View.GONE
        findViewById<View>(R.id.homeSearchClear).visibility = if (searchInput.text.isEmpty()) View.INVISIBLE else View.VISIBLE
        findViewById<View>(R.id.homeSearchClose).contentDescription =
            getString(if (archiveReturnQuery != null) R.string.org_search else R.string.home_search_close)
        updateSearchBack()
    }

    private fun updateSearchBack() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (!searching && !archive) {
            unregisterSearchBack()
        } else if (searchBack == null) {
            // The IME must get first refusal even when the active result set is empty.
            val callback = OnBackInvokedCallback { handleHomeBack() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            searchBack = callback
        }
    }

    private fun hideSearchKeyboard() {
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(searchInput.windowToken, 0)
    }

    private fun openArchivedSearch() {
        hideSearchKeyboard()
        searchInput.clearFocus()
        archiveReturnQuery = searchInput.text.toString()
        archive = true
        listReturn = null
        showSearchState()
        showHomeResults()
        countdownList.setSelectionFromTop(0, 0)
        scope.requestFocus()
    }

    private fun returnFromArchivedSearch() {
        val query = archiveReturnQuery ?: return
        hideSearchKeyboard()
        searchInput.clearFocus()
        archiveReturnQuery = null
        archive = false
        listReturn = null
        searchTokens = HomeEventSearch.tokens(query)
        searchInput.setText(query)
        searchInput.setSelection(query.length)
        showSearchState()
        showHomeResults()
        val shortcut = findViewById<View>(R.id.searchArchived)
        if (shortcut.isShown) shortcut.requestFocus()
    }

    private fun closeSearch() {
        if (archiveReturnQuery != null) {
            archive = false
            archiveReturnQuery = null
        }
        hideSearchKeyboard()
        searchInput.clearFocus()
        searching = false
        searchInput.text.clear()
        searchTokens = emptyList()
        showSearchState()
        if (showHomeResults()) restoreUnfilteredPosition()
        findViewById<View>(R.id.homeSearchButton).requestFocus()
    }

    private fun restoreUnfilteredPosition() {
        val anchor = homeAnchor ?: return
        homeAnchor = null
        if (monthly && !archive) listReturn = anchor else restorePosition(anchor)
    }

    private fun unregisterSearchBack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            searchBack?.let(onBackInvokedDispatcher::unregisterOnBackInvokedCallback)
            searchBack = null
        }
    }

    @SuppressLint("GestureBackNavigation")
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!handleHomeBack()) super.onBackPressed()
    }

    // Dispatch by the current screen, even if a newer device delivers legacy Back.
    private fun handleHomeBack(): Boolean {
        when {
            archiveReturnQuery != null -> returnFromArchivedSearch()
            searching -> closeSearch()
            archive -> selectScope(null, false)
            else -> return false
        }
        return true
    }

    private fun showFilteredList() = switchView(false)

    private fun switchView(showMonth: Boolean) {
        if (monthly == showMonth || archive || homeEvents == null) return
        hideSearchKeyboard()
        if (showMonth) listReturn = listAnchor()
        monthly = showMonth
        showSearchState()
        showHomeResults()
        moveMarker(true)
        val pane = findViewById<View>(if (monthly) R.id.monthAgenda else R.id.homeListPane)
        pane.animate().cancel()
        pane.alpha = 0.8f
        pane.animate().alpha(1f).setDuration(140).start()
    }

    private fun moveMarker(animated: Boolean) {
        val marker = findViewById<View>(R.id.homeMarker)
        val target = findViewById<View>(if (monthly) R.id.viewCalendar else R.id.viewList)
        if (target.width == 0 || archive) return
        val offset = target.left + (target.width - marker.width) / 2f - marker.left
        marker.animate().cancel()
        if (animated) marker.animate().translationX(offset).setDuration(170).start()
        else marker.translationX = offset
    }

    private fun refreshScopeTitle() {
        if (scope.visibility != View.VISIBLE) return
        val title = findViewById<TextView>(R.id.homeScopeTitle)
        val label = when {
            monthly && !archive -> getString(R.string.month_calendar)
            countdownList.firstVisiblePosition > 0 -> getString(R.string.org_filters)
            else -> adapter.firstSectionTitle() ?: getString(R.string.org_filters)
        }
        if (title.text != label) title.text = label
    }

    private fun setSearchFeedback(active: Boolean) {
        if (searchFeedback == active) return
        searchFeedback = active
        fun dp(value: Int) = Math.round(value * resources.displayMetrics.density)
        val card = emptyState.layoutParams as android.widget.FrameLayout.LayoutParams
        card.gravity = if (active) android.view.Gravity.TOP else android.view.Gravity.CENTER
        emptyState.layoutParams = card
        emptyState.scrollTo(0, 0)
        val pad = dp(if (active || wideHome) 12 else 28)
        findViewById<View>(R.id.emptyContent).setPadding(pad, pad, pad, pad)
        val title = emptyTitle.layoutParams as LinearLayout.LayoutParams
        title.topMargin = if (active) 0 else dp(14)
        emptyTitle.layoutParams = title
        emptyTitle.textSize = if (active) 16f else 21f
    }

    private fun arrangeArchiveFilter(archived: Boolean) {
        // Keep the original control, badge, listener and accessibility identity.
        val slot = findViewById<View>(R.id.homeFilterSlot)
        val row = findViewById<LinearLayout>(R.id.homeScopeRow)
        val tabs = findViewById<LinearLayout>(R.id.homeTabs)
        val target = if (archived) row else tabs
        if (slot.parent === target) return
        (slot.parent as LinearLayout).removeView(slot)
        val size = Math.round(48 * resources.displayMetrics.density)
        if (archived) row.addView(slot, 0, LinearLayout.LayoutParams(size, size))
        else tabs.addView(slot, tabs.indexOfChild(findViewById<View>(R.id.homeWidgetsDivider)),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        findViewById<View>(R.id.homeNavigation).visibility = if (archived) View.GONE else View.VISIBLE
        row.setBackgroundResource(if (archived) R.drawable.home_selector else 0)
        row.setPaddingRelative(0, 0, if (archived) size / 4 else 0, 0)
    }

    private fun renderViewMode(ready: Boolean) {
        arrangeArchiveFilter(ready && archive)
        val calendarVisible = ready && monthly && !archive
        findViewById<View>(R.id.homeListPane).visibility = if (calendarVisible && !searchFeedback) View.GONE else View.VISIBLE
        findViewById<View>(R.id.monthAgenda).visibility = if (calendarVisible && !searchFeedback) View.VISIBLE else View.GONE
        findViewById<View>(R.id.homeMarker).visibility = if (ready && !archive) View.VISIBLE else View.INVISIBLE
        for (id in intArrayOf(R.id.viewList, R.id.viewCalendar)) {
            findViewById<ImageButton>(id).apply {
                visibility = if (archive) View.GONE else View.VISIBLE
                isEnabled = ready
                isSelected = (id == R.id.viewCalendar) == calendarVisible
                setColorFilter(getColor(if (isSelected) R.color.accent_text else R.color.foreground))
            }
        }
    }

    private fun selectScope(id: String?, archived: Boolean) {
        if (archive == archived && filterId == id) return
        if (archiveReturnQuery != null && !archived && id == null) {
            returnFromArchivedSearch()
            return
        }
        if (archive != archived && searching) closeSearch()
        archive = archived
        filterId = id
        listReturn = null
        homeAnchor = null
        showSearchState()
        showHomeResults()
        countdownList.setSelectionFromTop(0, 0)
    }

    private fun showHomeResults(): Boolean {
        val events = homeEvents ?: return false
        val today = homeDate ?: return false
        val names = document.tags.associate { it.id to it.name }
        filterId?.let { if (it != HomeEventSearch.UNTAGGED && it !in names) filterId = null }
        updateHomeSpacing(events.isNotEmpty())
        val onlyArchived = events.isNotEmpty() && events.all { it.archived }
        val label = when {
            archive -> getString(R.string.org_archived)
            filterId == HomeEventSearch.UNTAGGED -> getString(R.string.org_untagged)
            else -> filterId?.let { names[it] }
        }
        scope.visibility = if (label != null || onlyArchived) View.VISIBLE else View.GONE
        findViewById<View>(R.id.homeScopeRow).visibility = scope.visibility
        adapter.firstSectionInToolbar = scope.visibility == View.VISIBLE && (!monthly || archive)
        filterButton.setColorFilter(getColor(if (label != null) R.color.accent_text else R.color.foreground))
        filterButton.isSelected = label != null
        val activeTag = document.tags.firstOrNull { !archive && it.id == filterId }
        findViewById<View>(R.id.homeFilterDot).apply {
            visibility = if (label == null) View.GONE else View.VISIBLE
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(activeTag?.color?.let { android.graphics.Color.parseColor(it) }
                    ?: this@MainActivity.getColor(R.color.accent_text))
            }
        }
        scope.text = activeTag?.let { tagLabel(listOf(it)) } ?: label ?: getString(R.string.org_archived)
        scope.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0, 0, if (label != null) R.drawable.ic_home_search_clear else 0, 0,
        )
        scope.contentDescription = if (label != null) "$label, " + getString(R.string.org_clear) else scope.text
        scope.setOnClickListener {
            if (archiveReturnQuery != null) returnFromArchivedSearch()
            else selectScope(null, label == null && onlyArchived)
        }
        val visible = HomeEventSearch.filter(events, searchTokens, names, filterId, archive)
        val actionVisibility = if (archive) View.GONE else View.VISIBLE
        addCountdownButton.visibility = if (searching) View.GONE else actionVisibility
        findViewById<View>(R.id.homeWidgets).visibility = actionVisibility
        findViewById<View>(R.id.homeWidgetsDivider).visibility = actionVisibility
        val noMatches = searching && searchTokens.isNotEmpty() && visible.isEmpty()
        val archivedCount = if (noMatches && !archive && filterId == null) {
            HomeEventSearch.filter(events, searchTokens, names, archive = true).size
        } else 0
        val shortcut = if (archivedCount > 0) getString(R.string.org_search_archived, archivedCount) else null
        setSearchFeedback(noMatches)
        findViewById<Button>(R.id.searchArchived).apply {
            visibility = if (shortcut != null) View.VISIBLE else View.GONE
            text = shortcut
            setOnClickListener { openArchivedSearch() }
        }
        emptyStateIcon.visibility = if (noMatches) View.GONE else View.VISIBLE
        emptyDescription.visibility = if (noMatches) View.GONE else View.VISIBLE
        emptyTitle.accessibilityLiveRegion = if (noMatches) View.ACCESSIBILITY_LIVE_REGION_POLITE
            else View.ACCESSIBILITY_LIVE_REGION_NONE
        emptyTitle.setText(if (noMatches) R.string.home_search_empty else R.string.empty_title)
        emptyDescription.setText(R.string.empty_description)
        if (visible.isEmpty() && !noMatches && (label != null || onlyArchived)) {
            emptyTitle.setText(when {
                archive -> R.string.org_archive_empty
                label == null -> R.string.org_all_archived
                else -> R.string.org_empty
            })
            emptyDescription.visibility = if (archive) View.VISIBLE else View.GONE
            if (archive) emptyDescription.setText(R.string.org_archive_help)
            emptyStateIcon.visibility = View.GONE
        }
        renderViewMode(true)
        submitHomeRows(visible, today)
        if (monthly && !archive) {
            clockHandler.removeCallbacks(clockTick)
            if (!noMatches) calendar.show(visible, today, searching && searchTokens.isNotEmpty(), when {
                label != null -> R.string.org_empty
                onlyArchived -> R.string.org_all_archived
                events.isEmpty() -> R.string.empty_title
                else -> R.string.month_empty
            }, ::showFilteredList)
        } else {
            listReturn?.let { restorePosition(it) }
            listReturn = null
            scheduleClockTick()
        }
        return true
    }

    private fun detachHomeRows() {
        if (detachedListAnchor != null) return
        detachedListAnchor = listAnchor()

        // Reset and Undo change the list and the height of its sibling notice.
        // Drop the old children before that layout instead of recycling them.
        clockHandler.removeCallbacks(clockTick)
        countdownList.emptyView = null
        countdownList.adapter = null
    }

    private fun submitHomeRows(events: List<CountdownEvent>, today: LocalDate) {
        adapter.submit(events, today)
        val anchor = detachedListAnchor ?: return
        detachedListAnchor = null
        countdownList.adapter = adapter
        countdownList.emptyView = emptyState
        restorePosition(anchor)
    }

    private fun restorePosition(anchor: HomeListAnchor) {
        if (adapter.count > 0) {
            val position = (0 until adapter.count).firstOrNull { adapter.getItem(it).id == anchor.eventId }
                ?: anchor.position.coerceIn(0, adapter.count - 1)
            countdownList.setSelectionFromTop(position, anchor.offset)
        }
    }

    private fun renderData(result: CountdownLoadResult, today: LocalDate) {
        when (result) {
            is CountdownLoadResult.Success -> {
                document = result.document
                adapter.tags = result.tags.associateBy { it.id }
                filterButton.isEnabled = true
                pendingArchive?.let { revision ->
                    result.events.firstOrNull { it.archived && com.santiagorodriguez.countaway.data.EventRevision.of(it) == revision }
                        ?.let(eventActions::offerArchiveUndo)
                    pendingArchive = null
                }
                eventActions.reconcileUndo(result.events)
                homeEvents = CountdownEventOrder.sortedForDisplay(result.events, today)
                homeDate = today
                showHomeResults()
                if (!searching) restoreUnfilteredPosition()
                countdownList.isEnabled = true
                setAddEnabled(true)
            }
            is CountdownLoadResult.Failure -> {
                updateHomeSpacing(false)
                setSearchFeedback(false)
                renderViewMode(false)
                filterButton.isEnabled = false
                scope.visibility = View.GONE
                findViewById<View>(R.id.homeScopeRow).visibility = View.GONE
                findViewById<View>(R.id.searchArchived).visibility = View.GONE
                homeEvents = null
                homeDate = null
                emptyDescription.visibility = View.VISIBLE
                emptyTitle.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_NONE
                submitHomeRows(emptyList(), today)
                clockHandler.removeCallbacks(clockTick)
                emptyStateIcon.visibility = View.GONE
                if (result.problem == CountdownDataProblem.UNSUPPORTED_SCHEMA) {
                    emptyTitle.setText(R.string.data_newer_version_title)
                    emptyDescription.setText(R.string.data_newer_version_description)
                } else {
                    emptyTitle.setText(R.string.data_error_title)
                    emptyDescription.setText(R.string.data_error_description)
                }
                countdownList.isEnabled = false
                setAddEnabled(false)
            }
        }
    }

    private fun openEditor(event: CountdownEvent) {
        startActivityForResult(Intent(this, EditorActivity::class.java)
            .putExtra(EditorActivity.EXTRA_EVENT_ID, EventTransport.wireId(event.id)), 8201)
    }

    private var pendingArchive: String? = null

    @Deprecated("Activity result bridge for the platform Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 8201 && resultCode == RESULT_OK) pendingArchive = data?.getStringExtra("archived_revision")
    }

    private fun showWidgetChoices() {
        val editor = com.santiagorodriguez.countaway.widget.EventWidgetEditor(this, document)
        val choices = mutableListOf(
            DialogChoice(getString(R.string.home_widget_single), R.drawable.ic_home_calendar,
                getString(R.string.home_widget_single_hint)),
            DialogChoice(getString(R.string.upcoming_name), R.drawable.ic_home_list,
                getString(R.string.home_widget_list_hint)),
        )
        if (editor.hasWidgets()) {
            choices.add(DialogChoice(getString(R.string.widget_home_edit_existing), R.drawable.ic_action_edit))
        }
        AlertDialog.Builder(this).setTitle(R.string.home_widgets)
            .setAdapter(DialogChoiceAdapter(this, choices, checkable = false)) { _, index ->
                when (index) {
                    0 -> chooseWidgetEvent()
                    1 -> startActivity(Intent(this, com.santiagorodriguez.countaway.widget.UpcomingPinActivity::class.java))
                    2 -> editor.show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun chooseWidgetEvent() {
        val events = homeEvents.orEmpty().filterNot { it.archived }
        if (events.isEmpty()) {
            AlertDialog.Builder(this).setMessage(R.string.widget_config_empty)
                .setPositiveButton(R.string.widget_create_countdown) { _, _ -> addCountdownButton.performClick() }
                .setNegativeButton(android.R.string.cancel, null).show()
            return
        }
        val formatter = java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
            .withLocale(resources.configuration.locales[0])
        val choices = events.map { event ->
            DialogChoice(EventTransport.preview(event.title).toString(), EventIconPresentation.drawableRes(event.icon),
                event.date.format(formatter))
        }
        AlertDialog.Builder(this).setTitle(R.string.widget_select_event)
            .setAdapter(DialogChoiceAdapter(this, choices, checkable = false)) { _, index -> openWidgetPinSetup(events[index]) }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun openWidgetPinSetup(event: CountdownEvent) {
        countdownList.clearHold()
        if (event.archived) { openEditor(event); return }
        startActivity(
            Intent(this, WidgetPinSetupActivity::class.java)
                .putExtra(WidgetPinSetupActivity.EXTRA_EVENT_ID, EventTransport.wireId(event.id)),
        )
    }

    private fun setAddEnabled(enabled: Boolean) {
        findViewById<ImageButton>(R.id.homeWidgets).isEnabled = enabled
        addCountdownButton.isEnabled = enabled
        addCountdownButton.alpha = if (enabled) 1f else 0.45f
    }

    private fun showThemePicker() {
        val anchor = findViewById<View>(R.id.themeButton)
        val focus = EditorDialogFocus(this).apply { capture(anchor) }
        val themes = ThemeManager.AppTheme.entries
        // An explicit app theme overrides the Activity; the application keeps the system night mode.
        val systemIsDark = (applicationContext.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val systemMode = if (systemIsDark) R.string.widget_appearance_dark
            else R.string.widget_appearance_light
        val choices = listOf(
            DialogChoice(
                title = getString(R.string.widget_appearance_system),
                iconRes = R.drawable.ic_theme_device,
                subtitle = getString(R.string.theme_system_current, getString(systemMode)),
            ),
            DialogChoice(getString(R.string.widget_appearance_light), R.drawable.ic_theme_sun),
            DialogChoice(getString(R.string.widget_appearance_dark), R.drawable.ic_theme_moon),
        )
        val picker = AlertDialog.Builder(this)
            .setTitle(R.string.widget_appearance_label)
            .setSingleChoiceItems(DialogChoiceAdapter(this, choices), themes.indexOf(ThemeManager.currentTheme(this))) { dialog, which ->
                dialog.dismiss()
                ThemeManager.setTheme(this, themes[which])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .create()
        picker.setOnDismissListener { focus.restore(anchor) }
        picker.show()
    }

    private fun renderThemeButton() {
        val button = findViewById<TextView>(R.id.themeButton)
        when (ThemeManager.currentTheme(this)) {
            ThemeManager.AppTheme.SYSTEM -> {
                button.text = "◐"
                button.contentDescription = getString(R.string.theme_follow_system)
            }
            ThemeManager.AppTheme.LIGHT -> {
                button.text = "☀"
                button.contentDescription = getString(R.string.widget_appearance_light)
            }
            ThemeManager.AppTheme.DARK -> {
                button.text = "☾"
                button.contentDescription = getString(R.string.widget_appearance_dark)
            }
        }
    }

    private companion object {
        const val STATE_SEARCH_OPEN = "home_search_open"
        const val STATE_SEARCH_QUERY = "home_search_query"
        const val STATE_SEARCH_ANCHOR_ID = "home_search_anchor_id"
        const val STATE_SEARCH_ANCHOR_POSITION = "home_search_anchor_position"
        const val STATE_SEARCH_ANCHOR_OFFSET = "home_search_anchor_offset"
        const val STATE_LANGUAGE_FOCUS = "language_focus"
        const val STATE_LANGUAGE_ACCESSIBILITY_FOCUS = "language_accessibility_focus"
    }
}
