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
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnDetach
import androidx.core.view.descendants
import dev.msritian.R
import dev.msritian.ui.observePromptBlur
import kotlin.math.roundToInt

/** Keep the framework's list, EditText and button listeners, including auto-dismiss. */
internal fun AlertDialog.stylePrompt(dark: Boolean) {
    val window = window ?: return
    val root = window.decorView as ViewGroup
    val density = context.resources.displayMetrics.density
    fun dp(value: Int) = (density * value).roundToInt()
    val width = dp((context.resources.configuration.screenWidthDp - 48).coerceIn(1, 320))
    val panel = GradientDrawable().apply {
        cornerRadius = dp(34).toFloat()
        setColor(context.getColor(if (dark) R.color.app_dark_surface_elevated else R.color.app_light_surface_elevated))
        setStroke((density * .5f).roundToInt().coerceAtLeast(1), 0x60FFFFFF)
        alpha = 250
    }
    window.setBackgroundDrawable(panel)
    window.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    val remove = window.observePromptBlur { panel.alpha = if (it) 222 else 250 }
    root.doOnDetach { remove() }
    val font = context.resources.getFont(R.font.inter)
    val primary = if (dark) Color.WHITE else Color.BLACK
    val secondary = context.getColor(if (dark) R.color.app_dark_text_secondary else R.color.app_light_text_secondary)
    val buttons = listOfNotNull(getButton(AlertDialog.BUTTON_NEGATIVE), getButton(AlertDialog.BUTTON_POSITIVE))
        .filter { it.visibility == View.VISIBLE }
    root.descendants.filterIsInstance<TextView>().filter { it !in buttons }.forEach { view ->
        val title = view.id != android.R.id.message && view !is android.widget.EditText
        view.typeface = Typeface.create(font, if (title) 600 else 400, false)
        view.textSize = if (title) 18f else 15f
        view.setTextColor(if (title) primary else secondary)
        view.gravity = Gravity.START or Gravity.CENTER_VERTICAL
    }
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
            setColor(if (dark) 0xFF454548.toInt() else 0xFFE5E5EA.toInt())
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
