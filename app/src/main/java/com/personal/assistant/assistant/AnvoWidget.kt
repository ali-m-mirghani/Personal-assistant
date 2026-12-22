package com.personal.assistant.assistant

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.personal.assistant.AssistActivity
import com.personal.assistant.R

/** Home screen buttons: open, speak, my tasks. The widget itself shows no data. */
class AnvoWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_anvo)
        views.setOnClickPendingIntent(R.id.widget_button, open(context, 0, null))
        views.setOnClickPendingIntent(R.id.widget_speak, open(context, 1, EXTRA_LISTEN))
        views.setOnClickPendingIntent(R.id.widget_tasks, open(context, 2, EXTRA_TASKS))
        manager.updateAppWidget(ids, views)
    }

    private fun open(context: Context, code: Int, flag: String?): PendingIntent {
        val intent = Intent(context, AssistActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (flag != null) intent.putExtra(flag, true)
        return PendingIntent.getActivity(
            context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val EXTRA_LISTEN = "com.personal.assistant.LISTEN"
        const val EXTRA_TASKS = "com.personal.assistant.TASKS"
    }
}
