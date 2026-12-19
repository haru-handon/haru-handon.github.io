package com.ohsang.util.haruhandon.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* ---------- 연속 출석: 다음 보너스 안내 ---------- */

/** "2일 뒤 +1돈" / "내일 +1돈" / "오늘 +4돈" */
@Composable
fun StreakHint(next: Pair<Int, Int>) {
    val (days, extra) = next
    val whenText = when (days) {
        0 -> "오늘"
        1 -> "내일"
        else -> "${days}일 뒤"
    }
    Text(
        "$whenText +${extra}돈",
        color = if (days <= 1) Palette.GoldHi else Palette.Gold,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .background(Palette.Gold.copy(alpha = if (days <= 1) 0.18f else 0.08f), RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/* ---------- 연속 출석 표창 리벳 (금고 문 오른쪽 위) ---------- */

fun medalName(days: Int): String = when (days) {
    7 -> "은빛"
    30 -> "금빛"
    100 -> "빛나는 금빛"
    500 -> "홍금빛"
    else -> "백금빛"
}

/** 표창 색: 7 은 · 30 금 · 100 빛나는 금 · 500 홍금 · 1000 백금 */
private class RivetLook(val fill: Brush, val rim: Color, val text: Color, val glow: Color?)

private fun lookOf(days: Int): RivetLook = when (days) {
    7 -> RivetLook(Brush.radialGradient(listOf(Color(0xFFF4F6F8), Color(0xFFB9BEC5), Color(0xFF6F757D))), Color(0xFF5B626B), Color(0xFF3A3F46), null)
    30 -> RivetLook(Brush.radialGradient(listOf(Color(0xFFFFF3C4), Color(0xFFE2B24A), Color(0xFF8A6316))), Color(0xFF6E4E12), Color(0xFF5A3D08), null)
    100 -> RivetLook(Brush.radialGradient(listOf(Color(0xFFFFF8D8), Color(0xFFF0C24E), Color(0xFF9A6E14))), Color(0xFF7A5612), Color(0xFF5A3D08), Color(0xFFFBE7A6))
    500 -> RivetLook(Brush.radialGradient(listOf(Color(0xFFFFE6DA), Color(0xFFE39A7C), Color(0xFF8E4A35))), Color(0xFF7A3C28), Color(0xFF4E2216), Color(0xFFF6C1A8))
    else -> RivetLook(Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0xFFDDE7EE), Color(0xFF8C9BA8))), Color(0xFF66727E), Color(0xFF2E3A46), Color(0xFFE8F4FF))
}

@Composable
fun VaultMedals(medals: List<Int>, fresh: Int?, modifier: Modifier = Modifier) {
    // 왼쪽 라벨처럼 세로로 쌓는다 (다섯 개가 가로로 서면 다이얼 표시에 닿는다)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        medals.forEach { Rivet(it, isFresh = it == fresh) }
    }
}

@Composable
private fun Rivet(days: Int, isFresh: Boolean) {
    val pop = remember(isFresh) { Animatable(if (isFresh) 0f else 1f) }
    LaunchedEffect(isFresh) {
        if (isFresh) pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f))
    }
    val big = days >= 100
    val look = lookOf(days)
    val d = if (big) 23.dp else 19.dp
    Box(
        Modifier
            .graphicsLayer {
                val s = 1.8f - 0.8f * pop.value
                scaleX = s
                scaleY = s
                alpha = pop.value.coerceIn(0f, 1f)
            }
            .size(d)
            .then(if (look.glow != null) Modifier.background(look.glow.copy(alpha = 0.28f), CircleShape).padding(2.dp) else Modifier)
            .background(look.fill, CircleShape)
            .border(1.dp, look.rim, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            days.toString(),
            color = look.text,
            fontSize = if (days >= 1000) 6.5.sp else if (big) 7.5.sp else 8.sp,
            fontFamily = SerifFamily,
            fontWeight = FontWeight.ExtraBold,
        )
    }
}

/* ---------- 알림 시간 ---------- */

fun timeLabel(h: Int, m: Int): String {
    val ampm = if (h < 12) "오전" else "오후"
    val hh = if (h % 12 == 0) 12 else h % 12
    return if (m == 0) "$ampm ${hh}시" else "$ampm ${hh}시 ${m}분"
}

fun notifyLabel(on: Boolean, time: Pair<Int, Int>): String =
    if (!on) "알림 끔" else "알림 %d:%02d".format(time.first, time.second)

private val CHOICES = listOf(6 to 0, 6 to 30, 7 to 0, 7 to 30, 8 to 0, 8 to 30, 9 to 0, 10 to 0, 12 to 0, 18 to 0, 20 to 0, 22 to 0)

/** 아래에서 올라오는 알림 시간 고르기 */
@Composable
fun NotifyTimeSheet(
    visible: Boolean,
    on: Boolean,
    time: Pair<Int, Int>,
    onPick: (Int, Int) -> Unit,
    onOff: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (visible) BackHandler(onBack = onDismiss)
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss),
        )
    }
    AnimatedVisibility(
        visible,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Palette.Panel, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .border(1.dp, Palette.Line, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding()
                    .padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 18.dp),
            ) {
                Text("알림 시간", color = Palette.GoldHi, fontSize = 17.sp, fontFamily = SerifFamily, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(4.dp))
                Text("매일 이 시간에 오늘의 금이 도착했다고 알려 드려요. 연속 보너스 날엔 그날 받을 금도 알려 드려요.", color = Palette.Muted, fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(14.dp))
                CHOICES.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { (h, m) ->
                            val sel = on && time == (h to m)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .background(if (sel) Palette.Gold else Color.White.copy(alpha = 0.04f), RoundedCornerShape(10.dp))
                                    .border(1.dp, if (sel) Palette.Gold else Palette.Line, RoundedCornerShape(10.dp))
                                    .clickable { onPick(h, m) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "%d:%02d".format(h, m),
                                    color = if (sel) Color(0xFF2A1C04) else Palette.Text,
                                    fontSize = 14.sp,
                                    fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .border(1.dp, Palette.Line, RoundedCornerShape(10.dp))
                        .clickable(onClick = onOff),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (on) "알림 끄기" else "알림 꺼져 있어요", color = if (on) Palette.Muted else Palette.Faint, fontSize = 13.sp)
                }
            }
        }
    }
}
