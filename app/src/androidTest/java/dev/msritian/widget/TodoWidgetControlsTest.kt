package dev.msritian.widget

import android.os.Build
import android.view.View
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.RemoteViews
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoWidgetControlsTest {
    @Test fun hiddenWidgetsScheduleAndCancelLocalRecovery() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        fun pending() = android.app.PendingIntent.getBroadcast(app, 0,
            android.content.Intent(app, TimetableWidgetActionReceiver::class.java).setAction(RETRY_WIDGETS),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_NO_CREATE)
        try {
            WidgetRecovery.update(app, hidden = true)
            assertTrue(pending() != null)
            WidgetRecovery.update(app, hidden = false)
            assertTrue(pending() == null)
            WidgetRecovery.update(app, hidden = true)
            for (index in 1..3) {
                WidgetRecovery.update(app, hidden = true, retryIndex = index)
                assertTrue(pending() != null)
            }
            WidgetRecovery.update(app, hidden = true, retryIndex = 4)
            assertTrue(pending() == null)
        } finally {
            WidgetRecovery.update(app, hidden = false)
        }
    }

    @Test
    fun compactAndStandardRowsExposeTheRightControlAndRebindTheTaskLabel() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        runner.runOnMainSync {
            for (compact in listOf(false, true)) {
                val layout = if (compact) R.layout.todo_widget_item_compact else R.layout.todo_widget_item
                fun row(item: TodoWidgetItem) = RemoteViews(context.packageName, layout).also {
                    HomeWidgetManager.bindTodoRowRemoteViews(context, it, item, compact, true)
                }
                fun label(item: TodoWidgetItem): String {
                    val text = if (Build.VERSION.SDK_INT < 31) item.title + ", " + formatTodoItemSubtitle(item) else item.title
                    return context.getString(R.string.todo_widget_complete_desc, text)
                }
                val first = TodoWidgetItem("first", "sample", "Practice", null, "Today", false)
                val parent = FrameLayout(context)
                val view = row(first).apply(context, parent)
                val control = view.findViewById<View>(R.id.todo_row_ring)
                assertEquals(label(first), control.contentDescription)
                assertTrue(control.isClickable)
                if (Build.VERSION.SDK_INT >= 31) {
                    assertTrue(control is CheckBox)
                    assertFalse((control as CheckBox).isChecked)
                    control.performClick()
                    assertTrue(control.isChecked)
                } else {
                    assertTrue(control is ImageButton)
                    assertTrue(control.isFocusable)
                    assertTrue(control.isImportantForAccessibility)
                    val minSize = 48 * context.resources.displayMetrics.density
                    assertTrue(control.layoutParams.width >= minSize - 0.5f)
                    assertTrue(control.layoutParams.height >= minSize - 0.5f)
                }
                val second = first.copy(id = "second", title = "Review", dateText = "Yesterday", isOverdue = true)
                row(second).reapply(context, view)
                assertEquals(label(second), control.contentDescription)
                if (control is CheckBox) assertFalse(control.isChecked)
            }
        }
    }
}
