package com.pgdevhouse.silentsignal

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import java.util.Date

/** Select the earliest enabled alarm with a valid future trigger. */
internal fun nextWidgetAlarm(entries: List<AlarmEntry>, now: Long): AlarmEntry? =
    entries.asSequence()
        .filter { !it.isTimer }
        .map { it.copy(due = it.nextWidgetDue(now)) }
        .filter { it.due > 0L && it.due >= now }
        .minByOrNull { it.due }

class NextAlarmWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        render(context, manager, intArrayOf(appWidgetId))
    }

    companion object {
        const val OPEN_ALARMS = "com.pgdevhouse.silentsignal.OPEN_ALARMS"

        /** Called whenever the alarm list, delivery permission, or schedule changes. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NextAlarmWidget::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
            val wideIds = manager.getAppWidgetIds(ComponentName(context, NextAlarmWideWidget::class.java))
            if (wideIds.isNotEmpty()) render(context, manager, wideIds, R.layout.widget_next_alarm_wide)
        }

        internal fun render(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            layout: Int = R.layout.widget_next_alarm
        ) {
            val store = SignalStore(context)
            val exactAllowed = SignalEngine.canSchedule(context)
            val next = if (exactAllowed) nextWidgetAlarm(store.alarms(), System.currentTimeMillis()) else null
            val intent = Intent(context, MainActivity::class.java)
                .setAction(OPEN_ALARMS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val open = PendingIntent.getActivity(context, 713, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

            for (id in ids) {
                val views = RemoteViews(context.packageName, layout)
                views.setOnClickPendingIntent(R.id.widget_root, open)
                if (next == null) {
                    views.setTextViewText(R.id.widget_time, context.getString(R.string.widget_no_alarm_time))
                    views.setTextViewText(R.id.widget_period, "")
                    views.setViewVisibility(R.id.widget_period, View.GONE)
                    // Stop and hide a previous countdown as soon as there is no next alarm.
                    views.setChronometer(R.id.widget_countdown, SystemClock.elapsedRealtime(), null, false)
                    views.setViewVisibility(R.id.widget_countdown, View.GONE)
                    val detail = if (exactAllowed) R.string.widget_no_alarm else R.string.widget_allow_alarms
                    views.setTextViewText(R.id.widget_detail, context.getString(detail))
                    views.setContentDescription(R.id.widget_root, context.getString(detail))
                } else {
                    val date = Date(next.due)
                    val use24h = DateFormat.is24HourFormat(context)
                    val time = DateFormat.format(if (use24h) "HH:mm" else "h:mm", date)
                    val period = if (use24h) "" else DateFormat.format("a", date).toString()
                    val day = DateFormat.format("EEE", date)
                    val isWide = layout == R.layout.widget_next_alarm_wide
                    val displayTime = if (isWide && !use24h) "$time $period" else time.toString()
                    views.setTextViewText(R.id.widget_time, displayTime)
                    views.setTextViewText(R.id.widget_period, if (isWide) "" else period)
                    views.setViewVisibility(R.id.widget_period, if (use24h || isWide) View.GONE else View.VISIBLE)
                    views.setTextViewText(R.id.widget_detail, day)

                    // The launcher Chronometer ticks locally; do not launch a service
                    // or send broadcasts every second just to refresh the countdown.
                    val countdownBase = alarmChronometerBase(next.due, System.currentTimeMillis(), SystemClock.elapsedRealtime())
                    views.setChronometerCountDown(R.id.widget_countdown, true)
                    views.setChronometer(
                        R.id.widget_countdown, countdownBase,
                        context.getString(R.string.widget_countdown_format), true
                    )
                    views.setViewVisibility(R.id.widget_countdown, View.VISIBLE)
                    val spokenTime = DateFormat.getTimeFormat(context).format(date)
                    views.setContentDescription(R.id.widget_root,
                        context.getString(R.string.widget_accessible_alarm, spokenTime, day.toString()))
                }
                manager.updateAppWidget(id, views)
            }
        }
    }
}

/** A separate widget picker entry with the same alarm data and a horizontal layout. */
class NextAlarmWideWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        NextAlarmWidget.render(context, manager, ids, R.layout.widget_next_alarm_wide)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        NextAlarmWidget.render(context, manager, intArrayOf(appWidgetId), R.layout.widget_next_alarm_wide)
    }
}
