package com.ohsang.util.haruhandon.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohsang.util.haruhandon.ads.RewardedAds
import com.ohsang.util.haruhandon.stats.Stats
import com.ohsang.util.haruhandon.notify.DailyReminder
import com.ohsang.util.haruhandon.share.ShareCard
import com.ohsang.util.haruhandon.data.Category
import com.ohsang.util.haruhandon.data.Fortune
import com.ohsang.util.haruhandon.data.HandonStore
import com.ohsang.util.haruhandon.data.donLabel
import com.ohsang.util.haruhandon.data.gramLabel
import com.ohsang.util.haruhandon.data.crossedNyang
import com.ohsang.util.haruhandon.data.nextTier
import com.ohsang.util.haruhandon.data.tierIndex
import com.ohsang.util.haruhandon.data.tierOf
import com.ohsang.util.haruhandon.sound.Haptics
import com.ohsang.util.haruhandon.sound.Sfx
import com.ohsang.util.haruhandon.sound.Sound
import com.ohsang.util.haruhandon.widget.HandonWidgets
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.roundToInt

private enum class Phase { Closed, Opening, Open, Closing }

@Composable
fun HomeScreen(
    store: HandonStore,
    sfx: Sfx,
    resumeTick: Int,
    onRequestNotification: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val haptics = remember(view) { Haptics(view) }
    val scope = rememberCoroutineScope()

    var phase by remember { mutableStateOf(Phase.Closed) }
    var today by remember { mutableStateOf(store.today()) }
    var shownDon by remember { mutableIntStateOf(store.totalDon()) }
    var streak by remember { mutableIntStateOf(store.streak()) }
    var fortuneVisible by remember { mutableStateOf(false) }
    var celebration by remember { mutableStateOf<CelebrationInfo?>(null) }
    var toast by remember { mutableStateOf<ToastMsg?>(null) }
    var soundOn by remember { mutableStateOf(store.soundOn) }
    var counts by remember { mutableStateOf(store.fortuneCounts()) }
    var labels by remember { mutableStateOf(store.completedCategories()) }
    var freshLabel by remember { mutableStateOf<Category?>(null) }
    var fortune by remember { mutableStateOf<Fortune?>(store.todayFortune()) }
    var fortuneIsNew by remember { mutableStateOf(false) }
    var dogamOpen by remember { mutableStateOf(false) }
    var bonus by remember { mutableStateOf<Fortune?>(store.bonusFortune()) }
    var bonusIsNew by remember { mutableStateOf(false) }
    var fakeAd by remember { mutableStateOf(false) }
    var medals by remember { mutableStateOf(store.medals()) }
    var freshMedal by remember { mutableStateOf<Int?>(null) }
    var nextBonus by remember { mutableStateOf(store.nextBonus()) }
    var plusAmount by remember { mutableIntStateOf(1) }
    var notifyOn by remember { mutableStateOf(store.notifyOn) }
    var notifyTime by remember { mutableStateOf(store.notifyHour to store.notifyMinute) }
    var timeSheet by remember { mutableStateOf(false) }

    val dial = remember { Animatable(0f) }
    val door = remember { Animatable(0f) }
    val lever = remember { Animatable(0f) }
    val lift = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    val plus = remember { Animatable(-1f) }
    val motion = remember { BarMotion() }
    val sparks = remember { SparkleField() }
    var stageRect by remember { mutableStateOf(Rect.Zero) }
    var barRect by remember { mutableStateOf(Rect.Zero) }

    fun reload() {
        today = store.today()
        shownDon = store.totalDon()
        streak = store.streak()
        counts = store.fortuneCounts()
        labels = store.completedCategories()
        fortune = store.todayFortune()
        fortuneIsNew = false
        bonus = store.bonusFortune()
        bonusIsNew = false
        medals = store.medals()
        nextBonus = store.nextBonus()
    }

    fun refreshWidgets() {
        scope.launch { HandonWidgets.updateAll(context) }
    }

    fun burstAt(stagePoint: Offset, count: Int) = with(density) {
        sparks.burst(stagePoint, count, 30.dp.toPx(), 80.dp.toPx(), 8.dp.toPx(), 20.dp.toPx())
    }

    // 앱으로 돌아왔을 때 날짜가 바뀌었으면 반영 (금고가 닫혀 있을 때만)
    LaunchedEffect(resumeTick) {
        if (phase == Phase.Closed && today != store.today()) {
            reload()
            fortuneVisible = false
        }
    }

    fun openVault() {
        if (phase != Phase.Closed) return
        phase = Phase.Opening
        Stats.log("game_start", mode = if (store.attendedToday()) "again" else "new")
        Stats.resetOnce("vault")
        scope.launch {
            val ticking = launch {
                repeat(19) { i ->
                    sfx.play(Sound.TICK, 0.55f, jitter = true)
                    if (i % 3 == 0) haptics.tick()
                    delay(70)
                }
            }
            launch { lever.animateTo(1f, tween(350)) }
            dial.animateTo(330f, tween(510, easing = FastOutSlowInEasing))
            dial.animateTo(150f, tween(410, easing = FastOutSlowInEasing))
            dial.animateTo(420f, tween(430, easing = FastOutSlowInEasing))
            ticking.cancel()

            sfx.play(Sound.CLUNK)
            haptics.thud()
            launch { door.animateTo(DOOR_OPEN_DEG, tween(950, easing = CubicBezierEasing(0.35f, 0.75f, 0.2f, 1f))) }
            delay(650)
            launch { lift.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f)) }
            delay(500)

            val before = store.totalDon()
            val skipped = store.daysSinceLastAttend()
            val isNew = store.attendToday()
            val after = store.totalDon()
            streak = store.streak()
            counts = store.fortuneCounts()
            fortune = store.todayFortune()
            fortuneIsNew = isNew && fortune?.let { counts[it.id] == 1 } == true
            val labelsAfter = store.completedCategories()
            val earned = (labelsAfter - labels).firstOrNull()
            val extra = if (isNew) store.todayExtra() else 0
            val medalsAfter = store.medals()
            val newMedal = (medalsAfter - medals.toSet()).maxOrNull()
            nextBonus = store.nextBonus()
            plusAmount = 1 + extra
            if (isNew) {
                if (extra > 0) Stats.log("streak_bonus", k = (1 + extra).toString())
                newMedal?.let { Stats.log("medal", k = it.toString()) }
                Stats.log("game_end", k = Stats.donBucket(after))
                Stats.log("streak", k = Stats.streakBucket(streak))
                if (skipped != null && skipped > 0) Stats.log("comeback", k = Stats.gapBucket(skipped))
                Stats.log("fortune", "daily", if (fortuneIsNew) "new" else "dup")
                earned?.let { Stats.log("label", k = it.name.lowercase()) }
                if (crossedNyang(before, after)) Stats.log("nyang", k = (after / 10).let { if (it >= 10) "10+" else it.toString() })
                if (tierIndex(after) != tierIndex(before)) Stats.log("tier_up", k = tierIndex(after).toString())
            }
            fortuneVisible = true
            phase = Phase.Open

            if (isNew) {
                sfx.play(Sound.CHIME)
                haptics.confirm()
                launch { flash.snapTo(0f); flash.animateTo(1f, tween(150)); flash.animateTo(0f, tween(850)) }
                launch { plus.snapTo(0f); plus.animateTo(1f, tween(1600, easing = LinearOutSlowInEasing)); plus.snapTo(-1f) }
                launch { motion.sweep() }
                burstAt(Offset(stageRect.width / 2, stageRect.height / 2), 12)
                launch {
                    val count = Animatable(before.toFloat())
                    count.animateTo(after.toFloat(), tween(700)) { shownDon = value.roundToInt() }
                    shownDon = after
                }
                refreshWidgets()

                val upgraded = tierOf(after).takeIf { it != tierOf(before) }
                // 연속 표창: 처음 받은 날은 문에 리벳을 단다 (문이 닫힐 때 보인다)
                if (newMedal != null) {
                    medals = medalsAfter
                    freshMedal = newMedal
                }
                val bonusMsg = if (extra > 0) "연속 ${streak}일째! 보너스 ${extra}돈 더 입고 · 총 ${donLabel(after)}" else null
                if (crossedNyang(before, after)) {
                    delay(1100)
                    sfx.play(Sound.FANFARE)
                    haptics.confirm()
                    celebration = CelebrationInfo(after, upgraded?.name)
                    if (earned != null) {
                        freshLabel = earned
                        labels = labelsAfter
                    }
                } else {
                    toast = ToastMsg(upgraded?.let { "${it.name}로 업그레이드됐어요!" } ?: bonusMsg ?: "금 1돈 입고! 총 ${donLabel(after)}")
                    if (newMedal != null) {
                        delay(1700)
                        sfx.play(Sound.CHIME)
                        haptics.confirm()
                        toast = ToastMsg("연속 ${newMedal}일 표창! 금고 문에 ${medalName(newMedal)} 리벳을 달았어요")
                    }
                    if (earned != null) {
                        delay(1700)
                        freshLabel = earned
                        labels = labelsAfter
                        sfx.play(Sound.CHIME)
                        haptics.confirm()
                        toast = ToastMsg("${earned.label} 문구를 다 모았어요! 금고에 라벨을 붙였어요")
                    }
                    if (!store.notificationAsked) {
                        store.notificationAsked = true
                        delay(1600)
                        onRequestNotification()
                    }
                }
            } else {
                sfx.play(Sound.TING)
                launch { motion.sweep() }
                toast = ToastMsg("오늘의 금 1돈은 이미 받았어요. 내일 또 만나요.")
            }
        }
    }

    /** 광고를 끝까지 본 뒤: 문구 하나 더 (금은 그대로) */
    fun grantBonus() {
        fakeAd = false
        val f = store.takeBonus() ?: return
        counts = store.fortuneCounts()
        bonus = f
        bonusIsNew = counts[f.id] == 1
        Stats.log("reward_done")
        Stats.log("fortune", "bonus", if (bonusIsNew) "new" else "dup")
        sfx.play(Sound.CHIME)
        haptics.confirm()
        val labelsAfter = store.completedCategories()
        val earned = (labelsAfter - labels).firstOrNull()
        if (earned != null) {
            Stats.log("label", k = earned.name.lowercase())
            freshLabel = earned
            labels = labelsAfter
            toast = ToastMsg("${earned.label} 문구를 다 모았어요! 금고에 라벨을 붙였어요")
        } else {
            toast = ToastMsg(if (bonusIsNew) "새 문구를 도감에 담았어요" else "문구를 하나 더 받았어요")
        }
        refreshWidgets()
    }

    fun askBonus() {
        Stats.log("reward_click")
        if (store.debugFakeAd()) {
            fakeAd = true
            return
        }
        val activity = context.findActivity() ?: return
        RewardedAds.show(
            activity,
            onReward = ::grantBonus,
            onUnavailable = {
                Stats.log("reward_notready")
                toast = ToastMsg("광고를 불러오지 못했어요. 잠시 후 다시 눌러 주세요")
            },
            onSkip = { Stats.log("reward_skip") },
        )
    }

    fun closeVault() {
        if (phase != Phase.Open) return
        phase = Phase.Closing
        Stats.log("vault_close")
        scope.launch {
            launch {
                motion.angle.animateTo(0f, tween(380))
                motion.base = 0f
            }
            lift.animateTo(0f, tween(380, easing = FastOutSlowInEasing))
            motion.reset()
            door.animateTo(0f, tween(850, easing = FastOutSlowInEasing))
            sfx.play(Sound.CLUNK)
            haptics.thud()
            lever.snapTo(0f)
            dial.snapTo(0f)
            phase = Phase.Closed
        }
    }

    fun tapBar(fx: Float, fy: Float) {
        if (phase != Phase.Open) return
        val p = Offset(
            barRect.left - stageRect.left + fx * barRect.width,
            barRect.top - stageRect.top + fy * barRect.height,
        )
        burstAt(p, 9)
        Stats.logOncePer("vault", "bar_tap")
        sfx.play(Sound.TING)
        haptics.tick()
        scope.launch { motion.sweep() }
    }

    fun flipped() {
        Stats.logOncePer("vault", "bar_flip")
        sfx.play(Sound.FLIP)
        haptics.tick()
        scope.launch {
            delay(380)
            motion.sweep()
        }
    }


    val tier = tierIndex(shownDon)

    // 보상형 버튼이 보이면 하루 한 번만 센다
    val bonusShown = fortuneVisible && fortune != null && bonus == null
    LaunchedEffect(bonusShown) { if (bonusShown) Stats.logOncePerDay("reward_offer") }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(0f to Palette.InkLift, 0.7f to Palette.Ink, 1f to Palette.Ink))
    ) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Header(shownDon, streak, nextBonus, soundOn, notifyLabel(notifyOn, notifyTime), { timeSheet = true }, counts.count { it.value > 0 }, {
                Stats.log("dogam_open", "head")
                dogamOpen = true
            }) {
                soundOn = !soundOn
                Stats.log("sound", k = if (soundOn) "on" else "off")
                store.soundOn = soundOn
                sfx.enabled = soundOn
            }
            TierLine(shownDon)

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { stageRect = it.boundsInRoot() },
                contentAlignment = Alignment.Center,
            ) {
                VaultStage(
                    tier = tier,
                    doorAngle = door.value,
                    dialAngle = dial.value,
                    leverTurn = lever.value,
                    lift = lift.value,
                    showHint = phase == Phase.Closed,
                    onDoorTap = ::openVault,
                    modifier = Modifier.fillMaxSize(),
                    labels = { VaultLabels(labels, freshLabel) },
                    medals = { VaultMedals(medals, freshMedal) },
                ) {
                    InteractiveGoldBar(
                        don = shownDon,
                        motion = motion,
                        enabled = phase == Phase.Open,
                        dim = shownDon == 0,
                        onTap = ::tapBar,
                        onFlip = { flipped() },
                        modifier = Modifier.onGloballyPositioned { barRect = it.boundsInRoot() },
                    )
                }
                GoldFlash(flash.value, Modifier.fillMaxSize())
                sparks.Layer(Modifier.fillMaxSize())
                PlusOne(plus.value, Modifier.align(Alignment.TopCenter).padding(top = 8.dp), plusAmount)
                GoldToast(toast, Modifier.align(Alignment.TopCenter).padding(top = 4.dp))
            }

            FortuneCard(
                today = today,
                fortune = if (fortuneVisible) fortune else null,
                isNew = fortuneIsNew,
                bonus = if (fortuneVisible) bonus else null,
                bonusIsNew = bonusIsNew,
                canBonus = fortuneVisible && fortune != null && bonus == null,
                onBonus = ::askBonus,
                onShare = {
                    fortune?.let { f ->
                        Stats.log("share_click", k = if (bonus == null) "daily" else "both")
                        ShareCard.share(context, today, store.totalDon(), f, bonus)
                    }
                },
            )
            Foot(
                open = phase == Phase.Open,
                onClose = ::closeVault,
                collected = counts.count { it.value > 0 },
                onOpenDogam = {
                    Stats.log("dogam_open", "foot")
                    dogamOpen = true
                },
            )

        }

        CollectionScreen(dogamOpen, counts, labels, onClose = { dogamOpen = false })
        AdStandIn(fakeAd, onRewarded = ::grantBonus)
        NotifyTimeSheet(
            visible = timeSheet,
            on = notifyOn,
            time = notifyTime,
            onPick = { h, m ->
                store.notifyOn = true
                store.notifyHour = h
                store.notifyMinute = m
                notifyOn = true
                notifyTime = h to m
                timeSheet = false
                Stats.log("notif_time", k = "%02d:%02d".format(h, m))
                DailyReminder.schedule(context)
                toast = ToastMsg("매일 ${timeLabel(h, m)}에 알려 드릴게요")
                onRequestNotification()
            },
            onOff = {
                store.notifyOn = false
                notifyOn = false
                timeSheet = false
                Stats.log("notif_time", k = "off")
                DailyReminder.cancel(context)
                toast = ToastMsg("아침 알림을 껐어요")
            },
            onDismiss = { timeSheet = false },
        )

        celebration?.let { info ->
            NyangCelebration(
                info = info,
                onDismiss = {
                    celebration = null
                    scope.launch { motion.sweep() }
                    if (!store.notificationAsked) {
                        store.notificationAsked = true
                        onRequestNotification()
                    }
                },
            )
        }
    }
}

/* ---------- 화면 조각 ---------- */

@Composable
private fun Header(
    don: Int,
    streak: Int,
    nextBonus: Pair<Int, Int>,
    soundOn: Boolean,
    notifyText: String,
    onNotify: () -> Unit,
    collected: Int,
    onOpenDogam: () -> Unit,
    onToggleSound: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 22.dp, top = 16.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(
                "하루 한돈",
                color = Palette.GoldHi,
                fontSize = 21.sp,
                fontFamily = SerifFamily,
                fontWeight = FontWeight.ExtraBold,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("연속 출석 ${streak}일", color = Palette.Muted, fontSize = 11.sp)
                Spacer(Modifier.width(8.dp))
                StreakHint(nextBonus)
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    notifyText,
                    color = if (notifyText.endsWith("끔")) Palette.Faint else Palette.Gold,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clickable(onClick = onNotify)
                        .padding(vertical = 4.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (soundOn) "효과음 켬" else "효과음 끔",
                    color = if (soundOn) Palette.Gold else Palette.Faint,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clickable(onClick = onToggleSound)
                        .padding(vertical = 4.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "도감 $collected/${com.ohsang.util.haruhandon.data.Fortunes.ALL.size}",
                    color = Palette.GoldHi,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .border(1.dp, Palette.GoldLo, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenDogam)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                donLabel(don),
                color = Palette.GoldHi,
                fontSize = 24.sp,
                fontFamily = SerifFamily,
                fontWeight = FontWeight.ExtraBold,
            )
            Text("${gramLabel(don)} · ${don}돈", color = Palette.Muted, fontSize = 11.5.sp)
        }
    }
}

@Composable
private fun TierLine(don: Int) {
    val tier = tierOf(don)
    val next = nextTier(don)
    val progress = if (next == null) 1f else (don - tier.min).toFloat() / (next.min - tier.min)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tier.name, color = Palette.Gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .weight(1f)
                .height(4.dp)
                .background(Palette.Line, RoundedCornerShape(2.dp))
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .background(
                        Brush.horizontalGradient(listOf(Palette.GoldLo, Palette.GoldHi)),
                        RoundedCornerShape(2.dp),
                    )
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            next?.let { "${it.short}까지 ${it.min - don}돈" } ?: "최고 단계",
            color = Palette.Muted,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun FortuneCard(
    today: LocalDate,
    fortune: Fortune?,
    isNew: Boolean,
    bonus: Fortune?,
    bonusIsNew: Boolean,
    canBonus: Boolean,
    onBonus: () -> Unit,
    onShare: () -> Unit,
) {
    val dow = today.dayOfWeek.getDisplayName(DateTextStyle.SHORT, Locale.KOREAN)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .background(Color.White.copy(alpha = 0.035f), RoundedCornerShape(14.dp))
            .border(1.dp, Palette.Line, RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .heightIn(min = 68.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("오늘의 재물운", color = Palette.Gold, fontSize = 11.sp, letterSpacing = 0.9.sp, fontWeight = FontWeight.SemiBold)
            if (fortune != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    fortune.category.label,
                    color = Palette.GoldHi,
                    fontSize = 10.5.sp,
                    modifier = Modifier
                        .border(1.dp, Palette.GoldLo, RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp),
                )
                Spacer(Modifier.width(6.dp))
                if (isNew) {
                    Text(
                        "NEW",
                        color = Color(0xFF2A1C04),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .background(Palette.Gold, RoundedCornerShape(8.dp))
                            .padding(horizontal = 6.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text("${today.monthValue}.${today.dayOfMonth} $dow", color = Palette.Faint, fontSize = 11.sp)
        }
        Spacer(Modifier.height(6.dp))
        if (fortune != null) {
            Text(
                fortune.text,
                color = Palette.Text,
                fontSize = 15.5.sp,
                lineHeight = 23.sp,
                fontFamily = SerifFamily,
                fontWeight = FontWeight.Bold,
            )
            if (bonus != null) {
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Line))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("하나 더", color = Palette.Gold, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    CategoryChip(bonus.category.label)
                    if (bonusIsNew) {
                        Spacer(Modifier.width(6.dp))
                        NewBadge()
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    bonus.text,
                    color = Palette.Text,
                    fontSize = 15.5.sp,
                    lineHeight = 23.sp,
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .border(1.dp, Palette.Line, RoundedCornerShape(16.dp))
                        .clickable(onClick = onShare)
                        .padding(start = 11.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ShareGlyph(Modifier.size(13.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("공유", color = Palette.GoldHi, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.weight(1f))
                if (canBonus) {
                    Row(
                        Modifier
                            .border(1.dp, Palette.GoldLo, RoundedCornerShape(16.dp))
                            .clickable(onClick = onBonus)
                            .padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("▶", color = Palette.Gold, fontSize = 9.sp)
                        Spacer(Modifier.width(6.dp))
                        Text("광고 보고 문구 하나 더 받기", color = Palette.GoldHi, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            Text("금고를 열면 오늘의 문구가 나와요.", color = Palette.Faint, fontSize = 13.sp)
        }
    }
}

@Composable
private fun CategoryChip(label: String) {
    Text(
        label,
        color = Palette.GoldHi,
        fontSize = 10.5.sp,
        modifier = Modifier
            .border(1.dp, Palette.GoldLo, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp),
    )
}

@Composable
private fun NewBadge() {
    Text(
        "NEW",
        color = Color(0xFF2A1C04),
        fontSize = 9.5.sp,
        fontWeight = FontWeight.ExtraBold,
        modifier = Modifier
            .background(Palette.Gold, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp),
    )
}

@Composable
private fun Foot(open: Boolean, onClose: () -> Unit, collected: Int, onOpenDogam: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(92.dp)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (open) "금괴를 잡고 옆으로 돌리면 뒷면이 보여요" else "하루 한 번 금고를 열면 금 1돈과 문구 하나를 받아요",
                color = Palette.Faint,
                fontSize = 11.5.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DogamButton(collected, onOpenDogam)
                if (open) {
                    Box(
                        Modifier
                            .background(Palette.Panel, RoundedCornerShape(22.dp))
                            .border(1.dp, Palette.Line, RoundedCornerShape(22.dp))
                            .clickable(onClick = onClose)
                            .padding(horizontal = 24.dp, vertical = 10.dp)
                    ) {
                        Text("금괴 넣기", color = Palette.Text, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

/** 문구 도감 입구: 금고 바로 아래 눈에 띄는 금테 버튼 */
@Composable
private fun DogamButton(collected: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .background(Palette.GoldLo.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
            .border(1.dp, Palette.Gold, RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("문구 도감", color = Palette.GoldHi, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Text("$collected/${com.ohsang.util.haruhandon.data.Fortunes.ALL.size}", color = Palette.Gold, fontSize = 12.sp)
        Spacer(Modifier.width(6.dp))
        Text("›", color = Palette.GoldHi, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

/** 공유 아이콘 (위로 나가는 화살표 + 상자). 아이콘 라이브러리 없이 직접 그린다 */
@Composable
private fun ShareGlyph(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.11f
        val c = Palette.Gold
        val cap = androidx.compose.ui.graphics.StrokeCap.Round
        drawLine(c, Offset(w / 2, h * 0.08f), Offset(w / 2, h * 0.62f), sw, cap)
        drawLine(c, Offset(w / 2, h * 0.08f), Offset(w * 0.3f, h * 0.28f), sw, cap)
        drawLine(c, Offset(w / 2, h * 0.08f), Offset(w * 0.7f, h * 0.28f), sw, cap)
        val box = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.32f, h * 0.42f); lineTo(w * 0.14f, h * 0.42f); lineTo(w * 0.14f, h * 0.94f)
            lineTo(w * 0.86f, h * 0.94f); lineTo(w * 0.86f, h * 0.42f); lineTo(w * 0.68f, h * 0.42f)
        }
        drawPath(box, c, style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = cap, join = androidx.compose.ui.graphics.StrokeJoin.Round))
    }
}
