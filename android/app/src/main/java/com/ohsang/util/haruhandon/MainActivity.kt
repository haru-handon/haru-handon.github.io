package com.ohsang.util.haruhandon

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.ohsang.util.haruhandon.ads.RewardedAds
import com.ohsang.util.haruhandon.data.HandonStore
import com.ohsang.util.haruhandon.notify.DailyReminder
import com.ohsang.util.haruhandon.sound.Sfx
import com.ohsang.util.haruhandon.stats.Stats
import com.ohsang.util.haruhandon.ui.HomeScreen

class MainActivity : ComponentActivity() {

    private lateinit var store: HandonStore
    private lateinit var sfx: Sfx
    private var resumeTick by mutableIntStateOf(0)

    /** 이번에 어디서 들어왔나 (아이콘·위젯·알림). 화면에 나올 때 한 번 쓰고 icon으로 돌린다 */
    private var entry = "icon"
    private val flusher = Handler(Looper.getMainLooper())
    private val flushEvery = object : Runnable {
        override fun run() {
            Stats.flush()
            flusher.postDelayed(this, 30_000)
        }
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Stats.log("notif_ask", k = if (granted) "granted" else "denied")
            if (granted) DailyReminder.schedule(this)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        store = HandonStore(this)
        Stats.init(this)
        entry = entryOf(intent)
        sfx = Sfx(this).apply { enabled = store.soundOn }

        DailyReminder.ensureChannel(this)
        DailyReminder.schedule(this)
        RewardedAds.start(this)

        setContent {
            HomeScreen(
                store = store,
                sfx = sfx,
                resumeTick = resumeTick,
                onRequestNotification = ::requestNotificationPermission,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        entry = entryOf(intent)
    }

    override fun onStart() {
        super.onStart()
        Stats.onForeground(store, entry)
        entry = "icon"
        flusher.postDelayed(flushEvery, 30_000)
    }

    override fun onStop() {
        flusher.removeCallbacks(flushEvery)
        Stats.onBackground()
        super.onStop()
    }

    private fun entryOf(intent: Intent?): String =
        when (intent?.getStringExtra(EXTRA_FROM)) {
            "widget" -> "widget"
            "notif" -> "notif"
            else -> "icon"
        }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    override fun onDestroy() {
        sfx.release()
        super.onDestroy()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        const val EXTRA_FROM = "from"
    }
}
