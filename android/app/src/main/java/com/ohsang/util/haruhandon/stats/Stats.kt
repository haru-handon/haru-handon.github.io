package com.ohsang.util.haruhandon.stats

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import com.ohsang.util.haruhandon.BuildConfig
import com.ohsang.util.haruhandon.data.HandonStore
import com.ohsang.util.haruhandon.widget.SmallGoldWidgetReceiver
import com.ohsang.util.haruhandon.widget.WideGoldWidgetReceiver
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.Executors

/**
 * 익명 사용 기록. 리포트 사이트(report.ohsangplay.com)에서 날짜별 횟수로만 본다.
 * - 기기 번호는 앱이 만든 무작위 값 (광고 ID 아님). 백업되지 않는 별도 파일에 둔다.
 * - 출석 날짜, 받은 문구 내용 같은 건 보내지 않는다. 이벤트 이름과 짧은 구간 값만.
 * - 모아 두었다가 30초마다, 화면을 벗어날 때 보낸다. 디버그 빌드는 보내지 않는다.
 * 이벤트 목록은 worker/src/events.ts 와 맞춘다.
 */
object Stats {
    private const val ENDPOINT = "https://api.ohsangplay.com/handon/api/events"
    private const val FILE = "handon_stats"
    private const val MAX_QUEUE = 200

    private val io = Executors.newSingleThreadExecutor()
    private val queue = ArrayList<JSONObject>()
    private var app: Context? = null
    private var sessionStart = 0L
    private val onceKeys = HashSet<String>()

    private val enabled get() = !BuildConfig.DEBUG

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
    }

    private fun prefs() = app!!.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun deviceId(): String {
        val p = prefs()
        p.getString("did", null)?.let { return it }
        val id = UUID.randomUUID().toString().replace("-", "").take(24)
        p.edit { putString("did", id) }
        return id
    }

    fun log(e: String, mode: String = "", k: String = "") {
        if (app == null) return
        synchronized(queue) {
            if (queue.size >= MAX_QUEUE) queue.removeAt(0)
            queue.add(JSONObject().put("e", e).put("mode", mode).put("k", k))
        }
    }

    /** 금고를 열 때마다 한 번만 세는 이벤트 (bar_tap, bar_flip) */
    fun logOncePer(scope: String, e: String) {
        val key = "$scope:$e"
        if (onceKeys.add(key)) log(e)
    }

    fun resetOnce(scope: String) {
        onceKeys.removeAll { it.startsWith("$scope:") }
    }

    /** 하루 한 번만 세는 이벤트 (reward_offer) */
    fun logOncePerDay(e: String, mode: String = "", k: String = "") {
        val p = prefs()
        val key = "day_$e"
        val today = LocalDate.now().toString()
        if (p.getString(key, null) == today) return
        p.edit { putString(key, today) }
        log(e, mode, k)
    }

    /** 앱이 화면에 나왔을 때. from = icon/widget/notif */
    fun onForeground(store: HandonStore, from: String) {
        if (app == null) return
        sessionStart = System.currentTimeMillis()
        log("open", tenure(store), from)
        dailyState(store)
    }

    /** 화면을 벗어날 때: 쓴 시간을 남기고 바로 보낸다 */
    fun onBackground() {
        if (sessionStart > 0) {
            val s = (System.currentTimeMillis() - sessionStart) / 1000
            log("session", k = when {
                s < 10 -> "lt10s"
                s < 30 -> "10-30s"
                s < 60 -> "30-60s"
                s < 180 -> "1-3m"
                else -> "3m+"
            })
            sessionStart = 0
        }
        flush()
    }

    private fun tenure(store: HandonStore): String {
        val p = prefs()
        val today = LocalDate.now()
        val first = p.getString("first_day", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: (store.days().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.minOrNull() ?: today)
                .also { d -> p.edit { putString("first_day", d.toString()) } }
        val d = ChronoUnit.DAYS.between(first, today)
        return when {
            d <= 0 -> "d0"
            d == 1L -> "d1"
            d < 7 -> "d2-6"
            d < 28 -> "w1-3"
            else -> "m1+"
        }
    }

    private fun dailyState(store: HandonStore) {
        val ctx = app ?: return
        val p = prefs()
        val today = LocalDate.now().toString()
        if (p.getString("st_day", null) == today) return
        p.edit { putString("st_day", today) }

        val notif = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        log("st_notif", k = if (notif) "on" else if (store.notificationAsked) "off" else "unset")
        val mgr = AppWidgetManager.getInstance(ctx)
        val widgets = runCatching {
            mgr.getAppWidgetIds(ComponentName(ctx, SmallGoldWidgetReceiver::class.java)).size +
                mgr.getAppWidgetIds(ComponentName(ctx, WideGoldWidgetReceiver::class.java)).size
        }.getOrDefault(0)
        log("st_widget", k = if (widgets >= 3) "3+" else widgets.toString())
        val dark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        log("st_theme", k = if (dark) "dark" else "light")
        log("st_don", k = donBucket(store.totalDon(), zero = true))
        log("st_dogam", k = dogamBucket(store.collectedCount()))
        log("st_labels", k = store.completedCategories().size.toString())
        log("st_sound", k = if (store.soundOn) "on" else "off")
    }

    fun flush() {
        if (app == null) return
        val batch: List<JSONObject>
        synchronized(queue) {
            if (queue.isEmpty()) return
            batch = queue.take(60)
            repeat(batch.size) { queue.removeAt(0) }
        }
        if (!enabled) return
        val body = JSONObject()
            .put("did", deviceId())
            .put("plat", "android")
            .put("ver", "${BuildConfig.VERSION_NAME}-${BuildConfig.VERSION_CODE}")
            .put("ev", JSONArray(batch))
            .toString()
        io.execute {
            val ok = runCatching {
                val c = URL(ENDPOINT).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.doOutput = true
                c.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray()) }
                val code = c.responseCode
                c.disconnect()
                code in 200..299 || code in 400..499 // 400대는 다시 보내도 같으니 버린다
            }.getOrDefault(false)
            if (!ok) synchronized(queue) {
                if (queue.size + batch.size <= MAX_QUEUE) queue.addAll(0, batch)
            }
        }
    }

    /* ---------- 구간 ---------- */

    /** zero=true: 하루 상태용 (0/1-9/…), false: 받은 직후용 (1/2-9/…) */
    fun donBucket(don: Int, zero: Boolean = false): String = when {
        don <= 0 -> "0"
        don < 10 -> if (zero) "1-9" else if (don == 1) "1" else "2-9"
        don < 30 -> "10-29"
        don < 100 -> "30-99"
        else -> "100+"
    }

    fun streakBucket(n: Int): String = when {
        n <= 1 -> "1"
        n == 2 -> "2"
        n < 7 -> "3-6"
        n < 14 -> "7-13"
        n < 30 -> "14-29"
        else -> "30+"
    }

    fun gapBucket(days: Long): String = when {
        days <= 1 -> "1"
        days < 7 -> "2-6"
        days < 30 -> "7-29"
        else -> "30+"
    }

    private fun dogamBucket(n: Int): String = when {
        n < 10 -> "0-9"
        n < 20 -> "10-19"
        n < 40 -> "20-39"
        n < 60 -> "40-59"
        else -> "60"
    }
}
