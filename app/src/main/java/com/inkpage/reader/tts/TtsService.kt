package com.inkpage.reader.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.inkpage.reader.MainActivity
import com.inkpage.reader.R
import com.inkpage.reader.util.AppLanguage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * TTS 朗读前台服务：保证熄屏/切后台时朗读不被系统回收，
 * 并提供通知栏播放控制（播放/暂停、上一句/下一句、停止）。
 *
 * 播放逻辑在单例 [TtsPlayer] 中，服务仅负责生命周期与通知。
 */
@AndroidEntryPoint
class TtsService : Service() {

    @Inject
    lateinit var ttsPlayer: TtsPlayer

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun attachBaseContext(newBase: Context) {
        // 通知栏文案跟随应用界面语言
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        // 跟随播放状态刷新通知；朗读结束时自动退出前台
        serviceScope.launch {
            ttsPlayer.state.collect { state ->
                if (state.active) {
                    updateNotification(state)
                } else {
                    stopSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> ttsPlayer.playPause()
            ACTION_NEXT -> ttsPlayer.next()
            ACTION_PREVIOUS -> ttsPlayer.previous()
            ACTION_STOP -> {
                ttsPlayer.stop()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                // 首次启动：立刻进入前台
                startForegroundCompat(buildNotification(ttsPlayer.state.value))
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            },
        )
    }

    private fun updateNotification(state: TtsState) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(state))
    }

    private fun buildNotification(state: TtsState): Notification {
        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val playPauseAction = NotificationCompat.Action(
            if (state.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (state.playing) getString(R.string.tts_pause) else getString(R.string.tts_play_action),
            actionIntent(ACTION_PLAY_PAUSE, 1),
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(state.bookTitle.ifBlank { getString(R.string.tts_playing) })
            .setContentText(state.currentSentence.take(60))
            .setContentIntent(contentIntent)
            .setOngoing(state.playing)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                android.R.drawable.ic_media_previous, getString(R.string.tts_prev),
                actionIntent(ACTION_PREVIOUS, 2),
            )
            .addAction(playPauseAction)
            .addAction(
                android.R.drawable.ic_media_next, getString(R.string.tts_next),
                actionIntent(ACTION_NEXT, 3),
            )
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.tts_stop),
                actionIntent(ACTION_STOP, 4),
            )
            .setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            this, requestCode,
            Intent(this, TtsService::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun createChannel() {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.tts_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        )
        channel.setShowBadge(false)
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "tts_playback"
        private const val NOTIFICATION_ID = 1001

        const val ACTION_PLAY_PAUSE = "com.inkpage.reader.tts.PLAY_PAUSE"
        const val ACTION_NEXT = "com.inkpage.reader.tts.NEXT"
        const val ACTION_PREVIOUS = "com.inkpage.reader.tts.PREVIOUS"
        const val ACTION_STOP = "com.inkpage.reader.tts.STOP"

        /** 开始朗读时调用，拉起前台服务。 */
        fun start(context: Context) {
            context.startForegroundService(Intent(context, TtsService::class.java))
        }
    }
}
