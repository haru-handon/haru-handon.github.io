package com.ohsang.util.haruhandon.notify

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ohsang.util.haruhandon.MainActivity
import com.ohsang.util.haruhandon.R
import com.ohsang.util.haruhandon.data.HandonStore
import com.ohsang.util.haruhandon.data.Rules
import com.ohsang.util.haruhandon.widget.HandonWidgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * 매일 정한 시간(기본 아침 8시) "오늘의 금 1돈 도착" 알림. 연속 보너스 날엔 그 돈을 알려 준다.
 * 정확한 알람 권한 없이 쓰는 방식이라 몇 분 늦게 올 수 있다.
 * 알림이 울릴 때마다 다음 날 것을 다시 예약하고, 위젯도 새 날짜로 갱신한다.
 */
object DailyReminder {
    const val CHANNEL_ID = "daily_gold"
    private const val NOTIFICATION_ID = 8

    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.channel_desc) }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val store = HandonStore(context)
        if (!store.notifyOn) {
            am.cancel(alarmIntent(context))
            return
        }
        val now = ZonedDateTime.now()
        var next = now.toLocalDate().atTime(store.notifyHour, store.notifyMinute).atZone(now.zone)
        if (!next.isAfter(now)) next = next.plusDays(1)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.toInstant().toEpochMilli(), alarmIntent(context))
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(alarmIntent(context))
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 1,
        Intent(context, ReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun show(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_FROM, "notif")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_goldbar)
            .setColor(0xFFDCAE42.toInt())
            .setContentTitle(titleFor(context))
            .setContentText("금고를 열어 오늘의 금과 덕담을 받아가세요.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // 권한이 그사이 꺼졌으면 조용히 넘어간다
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = HandonStore(context)
        if (!store.attendedToday()) DailyReminder.show(context)
        DailyReminder.schedule(context)
        refreshWidgets(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DailyReminder.schedule(context)
        refreshWidgets(context)
    }
}

private fun BroadcastReceiver.refreshWidgets(context: Context) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
        try {
            HandonWidgets.updateAll(context)
        } finally {
            pending.finish()
        }
    }

    /** 오늘 열면 연속 보너스를 받는 날이면 알림 제목에 알려 준다 */
    private fun titleFor(context: Context): String {
        val store = HandonStore(context)
        if (store.attendedToday()) return "오늘의 금 1돈이 도착했어요"
        val dayN = store.streak() + 1
        val extra = Rules.streakExtra(dayN)
        return if (extra > 0) "연속 ${dayN}일째! 오늘은 금 ${1 + extra}돈이 도착했어요" else "오늘의 금 1돈이 도착했어요"
    }
}
