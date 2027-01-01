package dev.msritian.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import dev.msritian.MainActivity
import dev.msritian.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal object TodoWidgetIntents {
    const val ACTION_OPEN_PLANNER = "dev.msritian.widget.OPEN_PLANNER"
    const val ACTION_ADD_TODO = "dev.msritian.widget.ADD_TODO"
    const val ACTION_OPEN_TODO_ITEM = "dev.msritian.widget.OPEN_TODO_ITEM"
    const val ACTION_COMPLETE_TODO_ITEM = "dev.msritian.widget.COMPLETE_TODO_ITEM"
    const val ACTION_MIDNIGHT_ROLLOVER = "dev.msritian.widget.TODO_MIDNIGHT_ROLLOVER"
    const val EXTRA_PLANNER_PROFILE_ID = "dev.msritian.extra.TODO_WIDGET_PROFILE_ID"
    const val EXTRA_PLANNER_ITEM_ID = "dev.msritian.extra.TODO_WIDGET_ITEM_ID"
    const val EXTRA_COMPACT = "dev.msritian.extra.TODO_WIDGET_COMPACT"
}

class TodoWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val scope = if (appWidgetIds.isEmpty()) {
            WidgetRefreshScope.TodoOnly
        } else {
            WidgetRefreshScope.TodoIds(appWidgetIds.toSet())
        }
        triggerRefresh(context, scope)
    }

    override fun onEnabled(context: Context) {
        triggerRefresh(context, WidgetRefreshScope.TodoOnly)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        triggerRefresh(context, WidgetRefreshScope.TodoIds(setOf(appWidgetId)))
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        triggerRefresh(context, WidgetRefreshScope.TodoOnly)
    }

    override fun onDisabled(context: Context) {
        HomeWidgetManager.cancelTodoMidnightAlarm(context)
    }

    private fun triggerRefresh(context: Context, scope: WidgetRefreshScope) {
        val appContext = context.applicationContext ?: return
        val pendingResult = goAsync()
        providerScope.launch {
            try {
                withTimeoutOrNull(8_000L) {
                    HomeWidgetManager.refreshNow(appContext, scope = scope)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val providerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

class TodoWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory {
        val compact = intent.getBooleanExtra(TodoWidgetIntents.EXTRA_COMPACT, false)
        return TodoWidgetFactory(applicationContext, compact)
    }

    private class TodoWidgetFactory(
        private val context: Context,
        private val compact: Boolean,
    ) : RemoteViewsFactory {
        @Volatile private var items: List<TodoWidgetItem> = emptyList()

        override fun onCreate() = Unit

        override fun onDataSetChanged() {
            items = HomeWidgetManager.cachedTodoItems(context)
        }

        override fun onDestroy() {
            items = emptyList()
        }

        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews? {
            val snapshot = items
            val item = snapshot.getOrNull(position) ?: return getLoadingView()
            val layoutRes = if (compact) R.layout.todo_widget_item_compact else R.layout.todo_widget_item
            return RemoteViews(context.packageName, layoutRes).apply {
                HomeWidgetManager.bindTodoRowRemoteViews(
                    context = context,
                    rowViews = this,
                    item = item,
                    compact = compact,
                    isLast = position == snapshot.lastIndex,
                )
                setOnClickFillInIntent(
                    R.id.todo_row_ring,
                    Intent().apply {
                        action = TodoWidgetIntents.ACTION_COMPLETE_TODO_ITEM
                        putExtra(TodoWidgetIntents.EXTRA_PLANNER_PROFILE_ID, item.profileId)
                        putExtra(TodoWidgetIntents.EXTRA_PLANNER_ITEM_ID, item.id)
                    },
                )
                setOnClickFillInIntent(
                    R.id.todo_row_body,
                    Intent().apply {
                        action = TodoWidgetIntents.ACTION_OPEN_TODO_ITEM
                        putExtra(TodoWidgetIntents.EXTRA_PLANNER_PROFILE_ID, item.profileId)
                        putExtra(TodoWidgetIntents.EXTRA_PLANNER_ITEM_ID, item.id)
                    },
                )
            }
        }

        override fun getLoadingView() = RemoteViews(context.packageName, R.layout.todo_widget_loading)

        override fun getViewTypeCount(): Int = 1

        override fun getItemId(position: Int): Long {
            val item = items.getOrNull(position) ?: return position.toLong()
            return (item.profileId.hashCode().toLong() shl 32) or
                (item.id.hashCode().toLong() and 0xFFFF_FFFFL)
        }

        override fun hasStableIds(): Boolean = true
    }
}

/**
 * Non-exported no-UI trampoline activity used as the single Android 14 `FLAG_MUTABLE`
 * `ListView` PendingIntent template target so row-text taps launch `MainActivity` with foreground
 * privilege while ring taps forward completion to [TodoWidgetActionReceiver] without showing UI.
 */
class TodoWidgetActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val incoming = intent
        when (incoming?.action) {
            TodoWidgetIntents.ACTION_OPEN_TODO_ITEM -> {
                val profileId = incoming.getStringExtra(TodoWidgetIntents.EXTRA_PLANNER_PROFILE_ID)
                    ?.takeIf { it.isNotBlank() }
                val itemId = incoming.getStringExtra(TodoWidgetIntents.EXTRA_PLANNER_ITEM_ID)
                    ?.takeIf { it.isNotBlank() }
                val launchIntent = Intent(this, MainActivity::class.java).apply {
                    action = TodoWidgetIntents.ACTION_OPEN_TODO_ITEM
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra(TodoWidgetIntents.EXTRA_PLANNER_PROFILE_ID, profileId)
                    putExtra(TodoWidgetIntents.EXTRA_PLANNER_ITEM_ID, itemId)
                }
                startActivity(launchIntent)
            }
            TodoWidgetIntents.ACTION_COMPLETE_TODO_ITEM -> {
                val profileId = incoming.getStringExtra(TodoWidgetIntents.EXTRA_PLANNER_PROFILE_ID)
                    ?.takeIf { it.isNotBlank() }
                val itemId = incoming.getStringExtra(TodoWidgetIntents.EXTRA_PLANNER_ITEM_ID)
                    ?.takeIf { it.isNotBlank() }
                if (profileId != null && itemId != null) {
                    val completeIntent = Intent(this, TodoWidgetActionReceiver::class.java).apply {
                        action = TodoWidgetIntents.ACTION_COMPLETE_TODO_ITEM
                        setPackage(packageName)
                        putExtra(TodoWidgetIntents.EXTRA_PLANNER_PROFILE_ID, profileId)
                        putExtra(TodoWidgetIntents.EXTRA_PLANNER_ITEM_ID, itemId)
                    }
                    sendBroadcast(completeIntent)
                }
                if (Build.VERSION.SDK_INT >= 34) {
                    overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
                    overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                }
            }
        }
        finish()
        if (Build.VERSION.SDK_INT < 34 && incoming?.action == TodoWidgetIntents.ACTION_COMPLETE_TODO_ITEM) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

class TodoWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val appContext = context?.applicationContext ?: return
        val action = intent?.action ?: return
        if (action != TodoWidgetIntents.ACTION_COMPLETE_TODO_ITEM &&
            action != TodoWidgetIntents.ACTION_MIDNIGHT_ROLLOVER
        ) {
            return
        }
        val profileId = intent.getStringExtra(TodoWidgetIntents.EXTRA_PLANNER_PROFILE_ID)
        val itemId = intent.getStringExtra(TodoWidgetIntents.EXTRA_PLANNER_ITEM_ID)
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                withTimeoutOrNull(8_000L) {
                    when (action) {
                        TodoWidgetIntents.ACTION_COMPLETE_TODO_ITEM -> {
                            if (!profileId.isNullOrBlank() && !itemId.isNullOrBlank()) {
                                HomeWidgetManager.completeTodoItem(appContext, profileId, itemId)
                            }
                        }
                        TodoWidgetIntents.ACTION_MIDNIGHT_ROLLOVER -> {
                            HomeWidgetManager.refreshNow(appContext, scope = WidgetRefreshScope.TodoOnly)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
