package com.santiagorodriguez.countaway.ui

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.santiagorodriguez.countaway.R
import com.santiagorodriguez.countaway.data.CountdownIo
import com.santiagorodriguez.countaway.data.CountdownMutationResult
import com.santiagorodriguez.countaway.data.CountdownMutations
import com.santiagorodriguez.countaway.data.CountdownValidation
import com.santiagorodriguez.countaway.model.CountdownDocument
import com.santiagorodriguez.countaway.model.EventTag
import java.util.UUID

/** A thin text-colored rim keeps even black and white swatches visible in both themes. */
private class TagDot(private val fill: Int) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int,
        fm: Paint.FontMetricsInt?): Int = kotlin.math.ceil(paint.textSize * 0.74f).toInt()

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float,
        top: Int, y: Int, bottom: Int, paint: Paint) {
        val size = paint.textSize
        val center = y + (paint.ascent() + paint.descent()) / 2f
        val original = paint.color
        canvas.drawCircle(x + size * 0.37f, center, size * 0.32f, paint)
        paint.color = fill
        canvas.drawCircle(x + size * 0.37f, center, size * 0.27f, paint)
        paint.color = original
    }
}

internal fun tagLabel(tags: List<EventTag>, limit: Int = 2): CharSequence = SpannableStringBuilder().apply {
    tags.take(limit).forEachIndexed { index, tag ->
        if (index > 0) append("   ")
        tag.color?.let {
            append("●")
            setSpan(TagDot(Color.parseColor(it)), length - 1, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            append("\u00A0")
        }
        append(tag.name)
    }
    if (tags.size > limit) append("  +").append((tags.size - limit).toString())
}

/** Each dialog works against one immutable catalog snapshot. */
internal class TagDialogs(
    private val host: Activity,
    private val document: CountdownDocument,
    private val updated: (CountdownDocument) -> Unit,
) {
    private var assignment: AlertDialog? = null
    private var editor: AlertDialog? = null

    fun dismiss() {
        editor?.dismiss()
        assignment?.dismiss()
    }

    private val tags = document.tags
    private fun dp(n: Int) = (n * host.resources.displayMetrics.density).toInt()
    private fun text(id: Int) = host.getString(id)
    private fun builder(title: Int) = AlertDialog.Builder(host).setTitle(title)
        .setNegativeButton(R.string.action_cancel, null)

    private fun rows(labels: List<CharSequence>, counts: Map<Int, Int> = emptyMap(), checked: Int = -1, groupEnd: Int = -1) =
        object : ArrayAdapter<CharSequence>(host, android.R.layout.simple_list_item_1, labels) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView as? LinearLayout ?: LinearLayout(parent.context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(48)
                    setPadding(dp(20), dp(8), dp(20), dp(8))
                    addView(TextView(context).apply {
                        textSize = 15f
                        setTextColor(host.getColor(R.color.foreground))
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(TextView(context).apply {
                        textSize = 13f
                        gravity = Gravity.CENTER
                        setTextColor(host.getColor(R.color.accent_text))
                        setBackgroundResource(R.drawable.home_selector)
                        setPadding(dp(10), dp(3), dp(10), dp(3))
                    }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
                }
                (row.getChildAt(0) as TextView).text = getItem(position)
                val total = counts[position]
                (row.getChildAt(1) as TextView).apply {
                    visibility = if (total == null) View.GONE else View.VISIBLE
                    text = total?.toString()
                }
                val label = row.getChildAt(0) as TextView
                row.setPadding(dp(20), dp(if (position == groupEnd) 16 else 8), dp(20), dp(8))
                label.typeface = if (position < groupEnd) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
                val selected = checked == position
                label.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0,
                    if (selected) R.drawable.ic_backup_check_circle else 0, 0)
                label.compoundDrawablePadding = dp(8)
                label.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(host.getColor(R.color.accent_text))
                row.contentDescription = listOfNotNull(label.text, total?.toString(),
                    text(R.string.widget_customize_selected).takeIf { selected }).joinToString(", ")
                return row
            }
        }

    private data class FilterChoice(
        val label: CharSequence, val total: Int, val id: String? = null, val archived: Boolean = false,
    )

    fun filters(filter: String?, archive: Boolean, select: (String?, Boolean) -> Unit) {
        val active = document.events.filterNot { it.archived }
        val counts = active.asSequence().flatMap { it.tagIds.asSequence() }.groupingBy { it }.eachCount()
        val choices = buildList {
            add(FilterChoice(text(R.string.org_all), active.size))
            add(FilterChoice(text(R.string.org_archived), document.events.size - active.size, archived = true))
            add(FilterChoice(text(R.string.org_untagged), active.count { it.tagIds.isEmpty() }, HomeEventSearch.UNTAGGED))
            tags.forEach { tag -> add(FilterChoice(tagLabel(listOf(tag)), counts[tag.id] ?: 0, tag.id)) }
        }
        val checked = choices.indexOfFirst { it.archived == archive && it.id == filter }
        val totals = choices.indices.associateWith { choices[it].total }
        val adapter = rows(choices.map { it.label }, totals, checked, choices.indexOfFirst { it.id != null })
        builder(R.string.org_filters).setAdapter(adapter) { _, i ->
            val choice = choices[i]
            select(choice.id, choice.archived)
        }.setNeutralButton(R.string.org_manage) { _, _ -> manage() }.show()
    }

    private fun manage() {
        if (tags.isEmpty()) return edit(null)
        val dialog = builder(R.string.org_manage)
            .setAdapter(rows(tags.map { tagLabel(listOf(it)) })) { _, i -> edit(tags[i]) }
        if (tags.size < CountdownValidation.MAX_TAGS)
            dialog.setPositiveButton(R.string.org_create) { _, _ -> edit(null) }
        dialog.show()
    }

    fun assign(selected: MutableSet<String>, pending: (String?) -> Unit, commit: (Set<String>?) -> Unit) {
        val dialog = builder(R.string.org_tags)
            .setMultiChoiceItems(tags.map { tagLabel(listOf(it)) }.toTypedArray(),
                BooleanArray(tags.size) { tags[it].id in selected }) { d, i, checked ->
                if (!checked) selected.remove(tags[i].id)
                else if (selected.size < CountdownValidation.MAX_TAGS_PER_EVENT) selected.add(tags[i].id)
                else {
                    (d as AlertDialog).listView.setItemChecked(i, false)
                    Toast.makeText(host, R.string.org_limit, Toast.LENGTH_SHORT).show()
                }
            }.setPositiveButton(android.R.string.ok) { _, _ -> commit(selected.toSet()) }
        dialog.setNegativeButton(R.string.action_cancel) { _, _ -> commit(null) }
            .setOnCancelListener { commit(null) }
        if (tags.size < CountdownValidation.MAX_TAGS)
            dialog.setNeutralButton(R.string.org_create, null)
        val picker = dialog.show()
        assignment = picker
        // Keep the picker underneath the form so Back and Cancel preserve staged choices.
        picker.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            if (selected.size >= CountdownValidation.MAX_TAGS_PER_EVENT) {
                Toast.makeText(host, R.string.org_limit, Toast.LENGTH_SHORT).show()
            } else {
                edit(null, pending) { tag ->
                    picker.dismiss()
                    commit(selected + tag.id)
                }
            }
        }
    }

    private fun edit(old: EventTag?, pending: (String?) -> Unit = {}, created: (EventTag) -> Unit = {}) {
        val panel = LinearLayout(host).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(6), dp(18), dp(6))
        }
        val name = EditText(host).apply {
            setSingleLine()
            setHint(R.string.org_name)
            setText(old?.name)
            textSize = 16f
            setTextColor(host.getColor(R.color.foreground))
            setHintTextColor(host.getColor(R.color.secondary_text))
            setBackgroundResource(R.drawable.control_surface)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            minHeight = dp(48)
        }
        panel.addView(name)
        name.compoundDrawablePadding = dp(10)
        val palette = TagPalette(host, old?.color) { code ->
            val dot = code?.let {
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setSize(dp(16), dp(16))
                    setColor(Color.parseColor(it))
                    setStroke(dp(1), host.getColor(R.color.outline))
                }
            }
            name.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
        }
        panel.addView(palette)
        val form = builder(if (old == null) R.string.org_create else R.string.org_manage)
            .setView(ScrollView(host).apply { addView(panel) })
            .setPositiveButton(R.string.action_save, null)
        if (old != null) form.setNeutralButton(R.string.action_delete) { _, _ ->
            val affected = document.events.count { old.id in it.tagIds }
            builder(R.string.action_delete)
                .setMessage(host.resources.getQuantityString(R.plurals.org_remove, affected, affected))
                .setPositiveButton(R.string.action_delete) { _, _ -> save(tags - old) {} }.show()
        }
        val dialog = form.show()
        editor = dialog
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val label = EventTag.displayName(name.text.toString())
            if (label.isBlank() || label.codePointCount(0, label.length) > EventTag.MAX_NAME_LENGTH ||
                tags.any { it.id != old?.id && EventTag.nameKey(it.name) == EventTag.nameKey(label) }) {
                name.error = host.getString(R.string.org_name_error)
                return@setOnClickListener
            }
            val tag = EventTag(old?.id ?: UUID.randomUUID().toString(), label, palette.selection)
            val replacement = if (old == null) tags + tag else tags.map { if (it == old) tag else it }
            it.isEnabled = false
            dialog.setCancelable(false)
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = false
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = false
            pending(tag.id)
            save(replacement, {
                pending(null)
                dialog.setCancelable(true)
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isEnabled = true
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = true
                it.isEnabled = true
            }) {
                dialog.dismiss()
                created(tag)
            }
        }
    }

    private fun save(tags: List<EventTag>, failed: () -> Unit = {}, done: () -> Unit) {
        val mutations = CountdownMutations(host.applicationContext)
        CountdownIo.submit({ mutations.replaceCatalog(document, tags) }) { result ->
            if (host.isFinishing || host.isDestroyed) return@submit
            if (result.getOrNull() == CountdownMutationResult.APPLIED) {
                updated(document.withCatalog(tags))
                done()
            } else {
                failed()
                Toast.makeText(host, if (result.isFailure) R.string.org_save_error else R.string.event_action_stale,
                    Toast.LENGTH_LONG).show()
            }
        }
    }
}
