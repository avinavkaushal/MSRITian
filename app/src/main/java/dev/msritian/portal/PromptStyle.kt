package dev.msritian.portal

import android.animation.ValueAnimator
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckedTextView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnDetach
import androidx.core.view.descendants
import dev.msritian.R
import dev.msritian.ui.observePromptBlur
import kotlin.math.roundToInt

internal enum class PromptTextRole {
    TITLE,
    MESSAGE,
    CHOICE,
    INPUT,
}

internal fun classifyPromptTextRole(
    viewId: Int,
    alertTitleId: Int,
    messageId: Int,
    isEditText: Boolean,
    isChoiceItem: Boolean,
    isButton: Boolean,
): PromptTextRole? = when {
    isButton -> null
    alertTitleId != 0 && viewId == alertTitleId -> PromptTextRole.TITLE
    messageId != 0 && viewId == messageId -> PromptTextRole.MESSAGE
    isEditText -> PromptTextRole.INPUT
    isChoiceItem -> PromptTextRole.CHOICE
    else -> null
}

private fun View.isDescendantOf(ancestor: View): Boolean {
    var current = parent
    while (current is View) {
        if (current === ancestor) return true
        current = current.parent
    }
    return false
}

/** Keep the framework's list, EditText and button listeners, including auto-dismiss. */
internal fun AlertDialog.stylePrompt(dark: Boolean) {
    val window = window ?: return
    val root = window.decorView as ViewGroup
    val density = context.resources.displayMetrics.density
    fun dp(value: Int) = (density * value).roundToInt()
    val width = dp((context.resources.configuration.screenWidthDp - 48).coerceIn(1, 320))
    val panel = GradientDrawable().apply {
        cornerRadius = dp(34).toFloat()
        setColor(context.getColor(if (dark) R.color.dialog_dark_surface else R.color.app_light_surface_elevated))
        setStroke((density * .5f).roundToInt().coerceAtLeast(1), 0x60FFFFFF)
        alpha = if (dark) 255 else 250
    }
    window.setBackgroundDrawable(panel)
    window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    val remove = window.observePromptBlur { panel.alpha = if (dark) 255 else if (it) 222 else 250 }
    root.doOnDetach { remove() }
    val font = context.resources.getFont(R.font.inter)
    val primary = if (dark) Color.WHITE else Color.BLACK
    val secondary = context.getColor(if (dark) R.color.dialog_dark_secondary else R.color.app_light_text_secondary)
    val allButtons = listOfNotNull(
        getButton(AlertDialog.BUTTON_NEGATIVE),
        getButton(AlertDialog.BUTTON_POSITIVE),
        getButton(AlertDialog.BUTTON_NEUTRAL),
    )
    val buttons = listOfNotNull(getButton(AlertDialog.BUTTON_NEGATIVE), getButton(AlertDialog.BUTTON_POSITIVE))
        .filter { it.visibility == View.VISIBLE }
    val alertTitleId = context.resources.getIdentifier("alertTitle", "id", "android")
    val list = listView
    fun applyTextStyle(view: TextView, role: PromptTextRole) {
        val (weight, size, color) = when (role) {
            PromptTextRole.TITLE -> Triple(600, 18f, primary)
            PromptTextRole.MESSAGE -> Triple(400, 15f, secondary)
            PromptTextRole.CHOICE -> Triple(400, 15f, primary)
            PromptTextRole.INPUT -> Triple(400, 15f, secondary)
        }
        view.typeface = Typeface.create(font, weight, false)
        view.textSize = size
        view.setTextColor(color)
        view.gravity = Gravity.START or Gravity.CENTER_VERTICAL
    }
    root.descendants.filterIsInstance<TextView>().forEach { view ->
        val isChoiceItem = view is CheckedTextView || (list != null && view.isDescendantOf(list))
        val role = classifyPromptTextRole(
            viewId = view.id,
            alertTitleId = alertTitleId,
            messageId = android.R.id.message,
            isEditText = view is EditText,
            isChoiceItem = isChoiceItem,
            isButton = view in allButtons,
        ) ?: return@forEach
        applyTextStyle(view, role)
    }
    list?.setOnHierarchyChangeListener(object : ViewGroup.OnHierarchyChangeListener {
        override fun onChildViewAdded(parent: View?, child: View?) {
            if (child == null) return
            if (child is TextView) applyTextStyle(child, PromptTextRole.CHOICE)
            if (child is ViewGroup) {
                child.descendants.filterIsInstance<TextView>()
                    .forEach { applyTextStyle(it, PromptTextRole.CHOICE) }
            }
        }
        override fun onChildViewRemoved(parent: View?, child: View?) = Unit
    })
    val bar = buttons.firstOrNull()?.parent as? ViewGroup ?: return
    val stack = buttons.size > 1 && buttons.any { it.paint.measureText(it.text.toString()) + dp(24) > (width - dp(50)) / 2 }
    val row = LinearLayout(context).apply {
        orientation = if (stack) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        setPadding(dp(10), dp(6), dp(10), dp(10))
    }
    bar.removeAllViews()
    bar.addView(row, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    buttons.forEachIndexed { index, button ->
        button.isAllCaps = false
        button.setSingleLine(false)
        button.typeface = Typeface.create(font, 600, false)
        button.setTextColor(primary)
        button.minHeight = dp(48)
        button.gravity = Gravity.CENTER
        button.setPadding(dp(12), dp(8), dp(12), dp(8))
        button.background = RippleDrawable(ColorStateList.valueOf(0x22000000), GradientDrawable().apply {
            cornerRadius = dp(100).toFloat()
            setColor(if (dark) context.getColor(R.color.dialog_dark_control) else 0xFFE5E5EA.toInt())
        }, null)
        val params = if (stack) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f)
        if (index > 0) {
            if (stack) params.topMargin = dp(10) else params.marginStart = dp(10)
        }
        row.addView(button, params)
    }
    if (ValueAnimator.areAnimatorsEnabled()) {
        root.alpha = 0f
        root.scaleX = .94f
        root.scaleY = .94f
        root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240)
            .setInterpolator(android.view.animation.OvershootInterpolator(.7f)).start()
    }
}
