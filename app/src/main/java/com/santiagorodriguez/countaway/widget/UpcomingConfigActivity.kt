package com.santiagorodriguez.countaway.widget

import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.countdown.CountdownTime
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownLoadResult
import com.santiagorodriguez.countaway.data.CountdownRepository
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.ui.BaseActivity
import com.santiagorodriguez.countaway.ui.InsetUtils
import com.santiagorodriguez.countaway.ui.SimpleItemSelectedListener

class UpcomingPinActivity : UpcomingConfigActivity()

open class UpcomingConfigActivity : BaseActivity() {
    private val pin get() = this is UpcomingPinActivity
    private val id get() = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
    private val manager get() = AppWidgetManager.getInstance(this)
    private lateinit var editor: WidgetCustomizationEditor
    private lateinit var appearance: Spinner
    private var filter: String? = null
    private var document: CountdownDocument? = null
    private var generation = 0

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setResult(RESULT_CANCELED)
        if (!pin && !UpcomingProvider.owns(this, id)) {
            finish()
            return
        }
        val initial = UpcomingStyle.decode(state?.getString("style"))
            ?: (if (pin) null else UpcomingProvider.style(this, id)) ?: UpcomingStyle()
        filter = initial.filter
        val scroll = ScrollView(this).apply { setBackgroundColor(getColor(R.color.background)) }
        setContentView(scroll)
        InsetUtils.applySystemBarPadding(scroll)
        val content = layoutInflater.inflate(R.layout.widget_config_footer, scroll, false) as LinearLayout
        val inset = (20 * resources.displayMetrics.density).toInt()
        content.setPadding(inset, inset, inset, inset)
        scroll.addView(content)
        content.addView(TextView(this).apply {
            setText(R.string.upcoming_name)
            setTextColor(getColor(R.color.foreground))
            gravity = Gravity.CENTER
            textSize = 24f
        }, 0)
        findViewById<View>(R.id.widgetCustomizeShowName).visibility = View.GONE
        findViewById<View>(R.id.widgetCountOnlyHint).visibility = View.GONE
        findViewById<Button>(R.id.widgetCreateButton).setOnClickListener {
            val tags = document?.tags ?: return@setOnClickListener
            val labels = listOf(getString(R.string.upcoming_all), getString(R.string.org_untagged)) + tags.map { it.name }
            val ids = listOf(null, UpcomingSelection.UNTAGGED) + tags.map { it.id }
            AlertDialog.Builder(this).setTitle(R.string.org_filters)
                .setSingleChoiceItems(labels.toTypedArray(), ids.indexOf(filter)) { dialog, position ->
                    filter = ids[position]
                    dialog.dismiss()
                    preview()
                }.show()
        }
        appearance = findViewById(R.id.widgetAppearanceSpinner)
        appearance.useWidgetOptions(WidgetAppearance.entries.map { getString(WidgetStyleLabels.appearance(it)) }, true)
        appearance.setSelection(initial.appearance.ordinal)
        editor = WidgetCustomizationEditor(this, findViewById(R.id.widgetCustomization),
            WidgetStyleSelection(initial.appearance, initial.background, initial.custom), state, ::preview)
        appearance.onItemSelectedListener = SimpleItemSelectedListener { preview() }
        findViewById<Button>(R.id.widgetSaveButton).apply {
            isEnabled = false
            if (pin) setText(R.string.upcoming_pin)
            setOnClickListener { save() }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::editor.isInitialized) return
        val token = ++generation
        val repository = CountdownRepository(applicationContext)
        CountdownIo.submit({ repository.loadResult() }) {
            if (!isDestroyed && !isFinishing && token == generation) {
                document = (it.getOrNull() as? CountdownLoadResult.Success)?.document
                preview()
            }
        }
    }

    private fun style() = UpcomingStyle(filter,
        WidgetAppearance.entries.getOrElse(appearance.selectedItemPosition) { WidgetAppearance.SYSTEM },
        editor.background, editor.value.copy(showTitle = true))

    private fun preview() {
        if (!::editor.isInitialized) return
        val chosen = style()
        editor.updateAppearance(chosen.appearance)
        val tag = document?.tags?.find { it.id == filter }
        val missing = filter != null && filter != UpcomingSelection.UNTAGGED && tag == null
        findViewById<Button>(R.id.widgetCreateButton).text = when (filter) {
            null -> getString(R.string.upcoming_all)
            UpcomingSelection.UNTAGGED -> getString(R.string.org_untagged)
            else -> tag?.name ?: getString(R.string.upcoming_missing)
        }
        findViewById<Button>(R.id.widgetSaveButton).isEnabled = document != null && !missing
        findViewById<TextView>(R.id.widgetStyleSummary).text = editor.backgroundLabel(chosen.background)
        val dimensions = if (pin) WidgetPreviewDimensions(280, 210) else WidgetPreviewGeometry.dimensions(
            manager.getAppWidgetOptions(id), resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE, false, resources.displayMetrics.density,
            WidgetPreviewDimensions(280, 210))
        val frame = findViewById<FrameLayout>(R.id.widgetPreviewFrame)
        val preview = UpcomingRenderer(this, AppWidgetManager.INVALID_APPWIDGET_ID, document,
            CountdownTime.snapshot(), chosen).render(dimensions.widthDp, dimensions.heightDp)
        frame.removeAllViews()
        frame.addView(preview.apply(this, frame))
        WidgetPreviewGeometry.fit(findViewById(R.id.widgetPreviewContainer), frame, dimensions)
    }

    private fun save() {
        val chosen = style()
        if (pin) {
            val views = UpcomingRenderer(this, AppWidgetManager.INVALID_APPWIDGET_ID, document,
                CountdownTime.snapshot(), chosen).render(280, 210)
            if (!WidgetPinning.requestUpcoming(this, chosen, views)) {
                Toast.makeText(this, R.string.upcoming_fallback, Toast.LENGTH_LONG).show()
                return
            }
        } else {
            if (!UpcomingProvider.owns(this, id)) return
            val app = applicationContext
            UpcomingProvider.preferences(app).edit().putString(id.toString(), chosen.encode()).apply()
            CountdownIo.execute {
                UpcomingProvider.refresh(app, CountdownTime.snapshot())
                WidgetUpdateScheduler.ensureScheduled(app)
            }
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        }
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::editor.isInitialized) {
            editor.saveState(outState)
            outState.putString("style", style().encode())
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (::editor.isInitialized) editor.dismissPicker()
        super.onDestroy()
    }
}

class UpcomingPinReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = WidgetPinResultReceiver.appWidgetIdFrom(intent)
        val style = UpcomingStyle.decode(intent.data?.getQueryParameter("style")) ?: return
        if (!UpcomingProvider.owns(context, id)) return
        val app = context.applicationContext
        val pending = goAsync()
        CountdownIo.execute {
            try {
                val prefs = UpcomingProvider.preferences(app)
                if (!prefs.contains(id.toString())) prefs.edit().putString(id.toString(), style.encode()).apply()
                UpcomingProvider.refresh(app, CountdownTime.snapshot())
                WidgetUpdateScheduler.ensureScheduled(app)
            } finally {
                pending.finish()
            }
        }
    }
}
