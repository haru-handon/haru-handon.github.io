package com.ohsang.util.haruhandon.data

import android.content.Context
import androidx.core.content.edit
import com.ohsang.util.haruhandon.BuildConfig
import java.time.LocalDate

/**
 * 출석 기록을 기기 안에만 저장한다 (SharedPreferences "handon").
 * 파일 이름은 백업 규칙(res/xml)과 맞춰야 한다.
 */
class HandonStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    init {
        migrateToCollection()
    }

    var soundOn: Boolean
        get() = prefs.getBoolean(KEY_SOUND, true)
        set(value) = prefs.edit { putBoolean(KEY_SOUND, value) }

    var notificationAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_ASKED, false)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFY_ASKED, value) }

    fun today(): LocalDate = LocalDate.now()

    fun days(): Set<String> = prefs.getStringSet(KEY_DAYS, emptySet())?.toSet() ?: emptySet()

    /** 모은 금 = 출석한 날 수 (1일 = 1돈) */
    /** 모은 금 = 출석한 날 수 + 연속 보너스로 더 받은 돈 */
    fun totalDon(): Int = days().size + extraDon().values.sum()

    /** 연속 보너스로 더 받은 돈 (날짜 → 더 받은 돈) */
    fun extraDon(): Map<String, Int> =
        (prefs.getString(KEY_EXTRA, null) ?: "").split(',').mapNotNull { part ->
            val kv = part.split('=')
            val v = kv.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            kv[0] to v
        }.toMap()

    /** 오늘 연속 보너스로 더 받은 돈 (0이면 보너스 없음) */
    fun todayExtra(): Int = extraDon()[today().toString()] ?: 0

    /** 지금까지 가장 길었던 연속 출석 */
    fun bestStreak(): Int {
        val sorted = days().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.sorted()
        var best = 0
        var run = 0
        var prev: LocalDate? = null
        for (d in sorted) {
            run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
            best = maxOf(best, run)
            prev = d
        }
        return best
    }

    /** 받은 연속 출석 표창 (7·30·100·500·1000일) */
    fun medals(): List<Int> = Rules.MEDALS.filter { bestStreak() >= it }

    /** 오늘 열면(이미 열었으면 내일) 다음 보너스까지 남은 날과 그날 더 받는 돈 */
    fun nextBonus(): Pair<Int, Int> {
        val n = streak()
        val todayDay = if (attendedToday()) n else n + 1
        var d = if (attendedToday()) n + 1 else n + 1
        while (Rules.streakExtra(d) == 0) d++
        return (d - todayDay) to Rules.streakExtra(d)
    }

    /* ---------- 알림 시간 ---------- */
    var notifyOn: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_ON, true)
        set(value) = prefs.edit { putBoolean(KEY_NOTIFY_ON, value) }
    var notifyHour: Int
        get() = prefs.getInt(KEY_NOTIFY_HOUR, 8)
        set(value) = prefs.edit { putInt(KEY_NOTIFY_HOUR, value) }
    var notifyMinute: Int
        get() = prefs.getInt(KEY_NOTIFY_MINUTE, 0)
        set(value) = prefs.edit { putInt(KEY_NOTIFY_MINUTE, value) }

    fun attendedToday(): Boolean = today().toString() in days()

    /** 마지막으로 금을 받은 날부터 어제까지 비운 날 수 (어제 받았으면 0, 기록이 없으면 null) */
    fun daysSinceLastAttend(): Long? {
        val last = days().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .filter { it < today() }.maxOrNull() ?: return null
        return java.time.temporal.ChronoUnit.DAYS.between(last, today()) - 1
    }

    /** 오늘 처음 금고를 열었으면 기록하고, 오늘의 문구를 하나 뽑아 도감에 넣은 뒤 true */
    fun attendToday(): Boolean {
        val key = today().toString()
        val current = days()
        if (key in current) return false
        val drawn = debugForced(KEY_DEBUG_NEXT) ?: Fortunes.draw()
        val counts = fortuneCounts().toMutableMap()
        counts[drawn.id] = (counts[drawn.id] ?: 0) + 1
        // 연속 보너스: 오늘이 연속 며칠째인지 보고 더 줄 돈을 정한다 (업데이트 이후 출석부터)
        val dayN = streak() + 1
        val extra = Rules.streakExtra(dayN)
        val extras = extraDon().toMutableMap().apply { if (extra > 0) put(key, extra) }
        prefs.edit {
            if (extra > 0) putString(KEY_EXTRA, extras.entries.joinToString(",") { "${it.key}=${it.value}" })
            putStringSet(KEY_DAYS, current + key)
            putString(KEY_COUNTS, encode(counts))
            putString(KEY_TODAY_FORTUNE, "$key|${drawn.id}")
            remove(KEY_DEBUG_NEXT)
        }
        return true
    }

    /* ---------- 문구 도감 ---------- */

    /** 문구 id → 받은 횟수 */
    fun fortuneCounts(): Map<Int, Int> = decode(prefs.getString(KEY_COUNTS, null))

    /** 오늘 뽑은 문구 (오늘 아직 금고를 안 열었으면 null) */
    fun todayFortune(): Fortune? {
        val raw = prefs.getString(KEY_TODAY_FORTUNE, null) ?: return null
        val (date, id) = raw.split('|').takeIf { it.size == 2 } ?: return null
        if (date != today().toString()) return null
        return id.toIntOrNull()?.let { Fortunes.of(it) }
    }

    /** 광고를 보고 하나 더 받은 오늘의 문구 (하루 한 번) */
    fun bonusFortune(): Fortune? {
        val raw = prefs.getString(KEY_BONUS, null) ?: return null
        val (date, id) = raw.split('|').takeIf { it.size == 2 } ?: return null
        if (date != today().toString()) return null
        return id.toIntOrNull()?.let { Fortunes.of(it) }
    }

    /** 오늘 금고를 열었고, 아직 보너스 문구를 안 받았을 때만 */
    fun canTakeBonus(): Boolean = todayFortune() != null && bonusFortune() == null

    /** 보상형 광고를 끝까지 본 뒤: 문구를 하나 더 뽑아 도감에 넣는다. 금은 늘지 않는다. */
    fun takeBonus(): Fortune? {
        if (!canTakeBonus()) return null
        val drawn = debugForced(KEY_DEBUG_BONUS) ?: Fortunes.draw()
        val counts = fortuneCounts().toMutableMap()
        counts[drawn.id] = (counts[drawn.id] ?: 0) + 1
        prefs.edit {
            putString(KEY_COUNTS, encode(counts))
            putString(KEY_BONUS, "${today()}|${drawn.id}")
            remove(KEY_DEBUG_BONUS)
        }
        return drawn
    }

    /** 디버그 캡처용: 실제 광고 대신 자리만 보여준다 */
    fun debugFakeAd(): Boolean = BuildConfig.DEBUG && prefs.getBoolean(KEY_DEBUG_FAKE_AD, false)

    fun collectedCount(): Int = fortuneCounts().keys.count { Fortunes.of(it) != null }

    /** 문구를 다 모은 카테고리 = 금고에 붙은 라벨 */
    fun completedCategories(): Set<Category> {
        val have = fortuneCounts().keys
        return Category.entries.filter { c -> Fortunes.inCategory(c).all { it.id in have } }.toSet()
    }

    /** 도감이 생기기 전 기록이 있으면, 그날 보여주던 문구를 모은 것으로 옮긴다 (한 번만) */
    private fun migrateToCollection() {
        if (prefs.contains(KEY_COUNTS)) return
        val counts = mutableMapOf<Int, Int>()
        days().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.forEach { d ->
            val f = Fortunes.legacyForDate(d)
            counts[f.id] = (counts[f.id] ?: 0) + 1
        }
        prefs.edit {
            putString(KEY_COUNTS, encode(counts))
            val t = today()
            if (t.toString() in days()) putString(KEY_TODAY_FORTUNE, "$t|${Fortunes.legacyForDate(t).id}")
        }
    }

    /** 디버그 빌드에서 캡처할 때만: 다음에 뽑힐 문구를 정해 둔다 */
    private fun debugForced(key: String): Fortune? {
        if (!BuildConfig.DEBUG) return null
        val id = prefs.getInt(key, -1)
        return if (id >= 0) Fortunes.of(id) else null
    }

    private fun encode(m: Map<Int, Int>) = m.entries.joinToString(",") { "${it.key}=${it.value}" }

    private fun decode(s: String?): Map<Int, Int> =
        s.orEmpty().split(',').mapNotNull { part ->
            val kv = part.split('=')
            val k = kv.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            val v = kv.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
            k to v
        }.toMap()

    fun streak(): Int {
        val set = days()
        var d = today()
        if (d.toString() !in set) d = d.minusDays(1)
        var n = 0
        while (d.toString() in set) {
            n++
            d = d.minusDays(1)
        }
        return n
    }


    companion object {
        const val FILE = "handon"
        private const val KEY_DAYS = "attended_days"
        private const val KEY_SOUND = "sound_on"
        private const val KEY_NOTIFY_ASKED = "notify_asked"
        private const val KEY_COUNTS = "fortune_counts"
        private const val KEY_TODAY_FORTUNE = "today_fortune"
        private const val KEY_DEBUG_NEXT = "debug_next_fortune"
        private const val KEY_BONUS = "bonus_fortune"
        private const val KEY_DEBUG_BONUS = "debug_next_bonus"
        private const val KEY_DEBUG_FAKE_AD = "debug_fake_ad"
        private const val KEY_EXTRA = "streak_extra"
        private const val KEY_NOTIFY_ON = "notify_on"
        private const val KEY_NOTIFY_HOUR = "notify_hour"
        private const val KEY_NOTIFY_MINUTE = "notify_minute"
    }
}
