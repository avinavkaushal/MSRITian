package dev.msritian.widget

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.database.DataSetObserver
import android.os.Build
import android.os.Parcel
import android.text.Spanned
import android.text.style.StyleSpan
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.msritian.R
import dev.msritian.data.TimelineStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class WidgetPreviewAndIdentityTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun exactSpec(dp: Int): Int {
        val density = context.resources.displayMetrics.density
        return View.MeasureSpec.makeMeasureSpec((dp * density).toInt(), View.MeasureSpec.EXACTLY)
    }

    private fun layoutPreview(view: View, widthDp: Int = 320, heightDp: Int = 204) {
        view.measure(exactSpec(widthDp), exactSpec(heightDp))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    private fun sampleTimetableDisplay(
        dayOffset: Int = 0,
        roomOverride: String? = null,
        statuses: List<TimelineStatus> = listOf(
            TimelineStatus.PAST,
            TimelineStatus.PAST,
            TimelineStatus.IN_PROGRESS,
            TimelineStatus.NEXT,
            TimelineStatus.UPCOMING,
            TimelineStatus.UPCOMING,
            TimelineStatus.UPCOMING,
            TimelineStatus.UPCOMING,
        ),
    ): HomeWidgetDisplayModel {
        val today = LocalDate.of(2026, 12, 18)
        val selected = today.plusDays(dayOffset.toLong())
        val classes = statuses.mapIndexed { index, status ->
            TimetableWidgetClass(
                id = "cls-$index",
                courseCode = "CS30$index",
                courseName = "Synthetic Course $index",
                startMinute = (8 + index) * 60,
                endMinute = (9 + index) * 60,
                batch = if (index == 2) "Batch 1" else null,
                room = if (index == 2 && roomOverride != null) roomOverride else "Room ${100 + index}",
                status = status,
            )
        }
        val snapshot = HomeWidgetSnapshot.TimetableDay(
            hasSyncedSemester = true,
            today = today,
            selectedDate = selected,
            dayOffset = dayOffset,
            classes = classes,
            isHoliday = false,
            holidayTitle = null,
        )
        return formatHomeWidgetDisplayModel(snapshot, Locale.US)
    }

    private fun sampleTodoSnapshot(count: Int = 8, firstTitle: String = "Lab Record 0"): TodoWidgetSnapshot.Todo =
        TodoWidgetSnapshot.Todo(
            items = List(count) { index ->
                TodoWidgetItem(
                    id = "item-$index",
                    profileId = "synthetic-profile",
                    title = if (index == 0) firstTitle else "Synthetic Task $index",
                    courseCode = if (index % 2 == 0) "CS30$index" else null,
                    dateText = if (index == 0) "Yesterday" else "Today, 5:00 PM",
                    isOverdue = index == 0,
                )
            },
            openCount = count,
            profileId = "synthetic-profile",
        )

    @Test
    fun timetablePreviewReusesAdapterPreservesScrollAndBindsViewHolderState() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = FrameLayout(context)
            val initial = sampleTimetableDisplay()
            HomeWidgetManager.applyPreview(parent, initial)
            val root = parent.getChildAt(0)
            val list = root.findViewById<ListView>(R.id.widget_timetable_list)
            layoutPreview(root)

            val firstAdapter = requireNotNull(list.adapter)
            var dataChanges = 0
            firstAdapter.registerDataSetObserver(object : DataSetObserver() {
                override fun onChanged() {
                    dataChanges++
                }
            })
            assertEquals(8, firstAdapter.count)
            assertTrue(firstAdapter.hasStableIds())

            // Simulate user scrolling preview away from the initial scrollTargetIndex (2).
            list.setSelection(0)
            layoutPreview(root)
            assertEquals(0, list.firstVisiblePosition)

            // Identical recomposition must reuse the adapter, emit no change, and preserve scroll.
            HomeWidgetManager.applyPreview(parent, initial)
            assertSame(firstAdapter, list.adapter)
            assertEquals(0, dataChanges)
            assertEquals(0, list.firstVisiblePosition)

            // Content edit with same date & scrollTargetIndex updates in place without resetting scroll.
            val updated = sampleTimetableDisplay(roomOverride = "Lab 404")
            HomeWidgetManager.applyPreview(parent, updated)
            assertSame(firstAdapter, list.adapter)
            assertEquals(1, dataChanges)
            assertEquals(0, list.firstVisiblePosition)

            // Verify ViewHolder binding for live, past, and last rows.
            val pastRow = firstAdapter.getView(0, null, list)
            assertEquals(View.INVISIBLE, pastRow.findViewById<View>(R.id.widget_row_live_bar).visibility)
            assertEquals(View.GONE, pastRow.findViewById<View>(R.id.widget_row_status).visibility)
            assertEquals(View.VISIBLE, pastRow.findViewById<View>(R.id.widget_row_divider).visibility)

            val liveRow = firstAdapter.getView(2, pastRow, list)
            assertSame(pastRow, liveRow)
            assertEquals(View.VISIBLE, liveRow.findViewById<View>(R.id.widget_row_live_bar).visibility)
            assertEquals("Now", liveRow.findViewById<TextView>(R.id.widget_row_status).text.toString())
            assertEquals("Batch 1 · Lab 404", liveRow.findViewById<TextView>(R.id.widget_row_subtitle).text.toString())
            assertEquals(context.getColor(R.color.widget_accent), liveRow.findViewById<TextView>(R.id.widget_row_start_time).currentTextColor)
            assertEquals(View.VISIBLE, liveRow.findViewById<View>(R.id.widget_row_divider).visibility)

            val lastRow = firstAdapter.getView(7, liveRow, list)
            assertEquals(View.GONE, lastRow.findViewById<View>(R.id.widget_row_divider).visibility)

            // Day step changes selectedDateIso & scrollTargetIndex, moving selection while reusing adapter.
            val nextDay = sampleTimetableDisplay(
                dayOffset = 1,
                statuses = listOf(
                    TimelineStatus.UPCOMING,
                    TimelineStatus.UPCOMING,
                    TimelineStatus.UPCOMING,
                    TimelineStatus.UPCOMING,
                    TimelineStatus.NEXT,
                    TimelineStatus.UPCOMING,
                    TimelineStatus.UPCOMING,
                    TimelineStatus.UPCOMING,
                ),
            )
            HomeWidgetManager.applyPreview(parent, nextDay)
            layoutPreview(root)
            assertSame(firstAdapter, list.adapter)
            assertEquals(4, list.selectedItemPosition.takeIf { it >= 0 } ?: list.firstVisiblePosition)

            // Locked/signed-out states hide rows and clear the adapter.
            HomeWidgetManager.applyPreview(parent, formatHomeWidgetDisplayModel(HomeWidgetSnapshot.DeviceLocked, Locale.US))
            assertEquals(View.GONE, list.visibility)
            assertNull(list.adapter)
            assertEquals("Details hidden", root.findViewById<TextView>(R.id.widget_empty_title).text.toString())
        }
    }

    @Test
    fun todoPreviewReusesAdapterPreservesRowRecyclingAndClearsWhenHidden() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = FrameLayout(context)
            val initial = sampleTodoSnapshot()
            HomeWidgetManager.applyTodoPreview(parent, initial)
            val root = parent.getChildAt(0)
            val list = root.findViewById<ListView>(R.id.todo_widget_list)
            layoutPreview(root)

            val firstAdapter = requireNotNull(list.adapter)
            var dataChanges = 0
            firstAdapter.registerDataSetObserver(object : DataSetObserver() {
                override fun onChanged() {
                    dataChanges++
                }
            })
            assertEquals(8, firstAdapter.count)

            // Identical recomposition reuses adapter and emits no dataset change.
            HomeWidgetManager.applyTodoPreview(parent, initial)
            assertSame(firstAdapter, list.adapter)
            assertEquals(0, dataChanges)

            // Snapshot mutation updates in place without replacing adapter.
            val updated = sampleTodoSnapshot(count = 7, firstTitle = "Updated Lab Record")
            HomeWidgetManager.applyTodoPreview(parent, updated)
            assertSame(firstAdapter, list.adapter)
            assertEquals(1, dataChanges)
            assertEquals(7, firstAdapter.count)

            // Verify ViewHolder binding + recycling for overdue and last rows.
            val overdueRow = firstAdapter.getView(0, null, list)
            val ring = overdueRow.findViewById<View>(R.id.todo_row_ring)
            if (Build.VERSION.SDK_INT >= 31) {
                assertTrue(ring is CheckBox)
                assertFalse((ring as CheckBox).isChecked)
            } else {
                assertTrue(ring is ImageButton)
            }
            val expectedDescTitle = if (Build.VERSION.SDK_INT < 31) {
                "Updated Lab Record, Overdue · CS300 · Yesterday"
            } else {
                "Updated Lab Record"
            }
            assertEquals(
                context.getString(R.string.todo_widget_complete_desc, expectedDescTitle),
                ring.contentDescription,
            )
            assertEquals("Updated Lab Record", overdueRow.findViewById<TextView>(R.id.todo_row_title).text.toString())
            val overdueSubtitle = overdueRow.findViewById<TextView>(R.id.todo_row_subtitle).text as Spanned
            assertTrue(overdueSubtitle.toString().startsWith("Overdue · CS300 · Yesterday"))
            assertTrue(overdueSubtitle.getSpans(0, TODO_OVERDUE_WORD.length, StyleSpan::class.java).isNotEmpty())
            assertEquals(View.VISIBLE, overdueRow.findViewById<View>(R.id.todo_row_divider).visibility)

            val lastRow = firstAdapter.getView(6, overdueRow, list)
            assertSame(overdueRow, lastRow)
            assertEquals(View.GONE, lastRow.findViewById<View>(R.id.todo_row_divider).visibility)

            // Distinct hidden states clear the adapter and never retain previous titles.
            HomeWidgetManager.applyTodoPreview(parent, TodoWidgetSnapshot.ReadError)
            assertEquals(View.GONE, list.visibility)
            assertNull(list.adapter)
            assertEquals(
                context.getString(R.string.todo_widget_error_title),
                root.findViewById<TextView>(R.id.todo_widget_empty_title).text.toString(),
            )
        }
    }

    private class MutableConfigContext(
        base: Context,
        initialConfig: Configuration,
    ) : ContextWrapper(base) {
        private var active: Context = base.createConfigurationContext(initialConfig)
        private val inflater: LayoutInflater = LayoutInflater.from(base).cloneInContext(this)

        fun updateConfig(config: Configuration) {
            active = baseContext.createConfigurationContext(config)
        }

        override fun getResources(): Resources = active.resources
        override fun getTheme(): Resources.Theme = active.theme
        override fun getAssets(): AssetManager = active.assets
        override fun getSystemService(name: String): Any? =
            if (Context.LAYOUT_INFLATER_SERVICE == name) inflater else super.getSystemService(name)
    }

    @Test
    fun timetablePreviewReinflatesRootChromeWhenConfigurationChanges() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val baseConfig = Configuration(context.resources.configuration).apply {
                fontScale = 1.0f
            }
            val largeConfig = Configuration(baseConfig).apply {
                fontScale = 1.5f
            }
            val wrapper = MutableConfigContext(context, baseConfig)
            val parent = FrameLayout(wrapper)
            val display = sampleTimetableDisplay()

            HomeWidgetManager.applyPreview(parent, display)
            val firstRoot = parent.getChildAt(0)
            val firstHeaderSize = firstRoot.findViewById<TextView>(R.id.widget_header_day).textSize

            // Configuration change must reinflate root chrome instead of reusing stale view via reapply.
            wrapper.updateConfig(largeConfig)
            HomeWidgetManager.applyPreview(parent, display)
            val secondRoot = parent.getChildAt(0)
            val secondHeaderSize = secondRoot.findViewById<TextView>(R.id.widget_header_day).textSize
            assertNotSame(firstRoot, secondRoot)
            assertTrue(secondHeaderSize > firstHeaderSize)

            // Subsequent render with the same updated configuration reuses the reinflated root.
            HomeWidgetManager.applyPreview(parent, display)
            assertSame(secondRoot, parent.getChildAt(0))
        }
    }

    @Test
    fun todoPreviewReinflatesRootChromeWhenConfigurationChanges() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val baseConfig = Configuration(context.resources.configuration).apply {
                fontScale = 1.0f
            }
            val largeConfig = Configuration(baseConfig).apply {
                fontScale = 1.5f
            }
            val wrapper = MutableConfigContext(context, baseConfig)
            val parent = FrameLayout(wrapper)
            val snapshot = sampleTodoSnapshot()

            HomeWidgetManager.applyTodoPreview(parent, snapshot)
            val firstRoot = parent.getChildAt(0)
            val firstTitleSize = firstRoot.findViewById<TextView>(R.id.todo_widget_title).textSize

            // Configuration change must reinflate root chrome instead of reusing stale view via reapply.
            wrapper.updateConfig(largeConfig)
            HomeWidgetManager.applyTodoPreview(parent, snapshot)
            val secondRoot = parent.getChildAt(0)
            val secondTitleSize = secondRoot.findViewById<TextView>(R.id.todo_widget_title).textSize
            assertNotSame(firstRoot, secondRoot)
            assertTrue(secondTitleSize > firstTitleSize)

            // Subsequent render with the same updated configuration reuses the reinflated root.
            HomeWidgetManager.applyTodoPreview(parent, snapshot)
            assertSame(secondRoot, parent.getChildAt(0))
        }
    }

    @Test
    fun adapterUriIdentityContractsAndRemoteViewsParcelingRemainIntact() {
        val display = sampleTimetableDisplay(dayOffset = 0)
        val timetableUri = HomeWidgetManager.timetableAdapterUri(7, display)
        assertEquals("msritian://widget-timetable/7", "${timetableUri.scheme}://${timetableUri.host}${timetableUri.path}")
        assertEquals(display.selectedDateIso, timetableUri.getQueryParameter("date"))
        assertEquals(display.scrollTargetIndex.toString(), timetableUri.getQueryParameter("scroll"))

        val todoLegacyUri = HomeWidgetManager.todoAdapterUri(9, compact = false, sdkInt = 30, epoch = 42L)
        assertEquals("msritian://todo-widget/9/standard/42", todoLegacyUri.toString())
        val todoModernUri = HomeWidgetManager.todoAdapterUri(9, compact = true, sdkInt = 31, epoch = 42L)
        assertEquals("msritian://todo-widget/9/compact", todoModernUri.toString())

        // Verify sized RemoteViews (including RemoteViews copy variants on API 31+) parcel cleanly.
        val cases = listOf(
            HomeWidgetManager.buildRemoteViewsForWidget(context, 7, display),
            HomeWidgetManager.buildRemoteViewsForWidget(context, 7, formatHomeWidgetDisplayModel(HomeWidgetSnapshot.DeviceLocked, Locale.US)),
            HomeWidgetManager.buildTodoRemoteViewsForWidget(context, 9, sampleTodoSnapshot(count = 2)),
            HomeWidgetManager.buildTodoRemoteViewsForWidget(context, 9, TodoWidgetSnapshot.ReadError),
        )
        for (views in cases) {
            val parcel = Parcel.obtain()
            try {
                views.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                val roundTripped = RemoteViews.CREATOR.createFromParcel(parcel)
                assertNotNull(roundTripped)
                assertEquals(context.packageName, roundTripped.`package`)
            } finally {
                parcel.recycle()
            }
        }
    }
}
