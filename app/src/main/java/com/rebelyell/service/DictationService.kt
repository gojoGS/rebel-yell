package com.rebelyell.service

import android.Manifest
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.widget.Toast
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rebelyell.audio.PcmRecorder
import com.rebelyell.gemini.GeminiCleanupClient
import com.rebelyell.settings.SettingsStore
import com.rebelyell.settings.languageSummary
import com.rebelyell.soniox.SonioxRealtimeClient

class DictationService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var client: SonioxRealtimeClient? = null
    private var recorder: PcmRecorder? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var inForeground = false
    private var finishing = false
    private var delivered = false
    private var pendingStop = false
    private var cleaning = false
    private var cleanup: GeminiCleanupClient? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopDictation()
            ACTION_CANCEL -> cancelDictation()
            else -> startDictation()
        }
        return START_NOT_STICKY
    }

    private fun startDictation() {
        if (client != null) return

        val settings = SettingsStore.load(this)
        if (settings.apiKey.isBlank()) {
            fail("Add your Soniox API key in Rebel Yell.")
            return
        }
        if (settings.smartDictation && settings.geminiApiKey.isBlank()) {
            fail("Add your Gemini API key in Rebel Yell for smart dictation.")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            fail("Microphone permission is missing.")
            return
        }

        NotificationHelper.ensureChannel(this)
        try {
            val notification = NotificationHelper.build(this, languageSummary(settings.languages))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceCompat.startForeground(
                    this,
                    NotificationHelper.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
                )
            } else {
                startForeground(NotificationHelper.NOTIFICATION_ID, notification)
            }
            inForeground = true
        } catch (e: Exception) {
            fail("Android blocked the microphone service: ${e.message}")
            return
        }

        acquireWakeLock()
        DictationBus.setPhase(DictationPhase.Connecting)

        val realtime = SonioxRealtimeClient(
            apiKey = settings.apiKey,
            languages = settings.languages,
            terms = settings.terms,
            listener = object : SonioxRealtimeClient.Listener {
                override fun onOpen() {
                    handler.post {
                        if (pendingStop) {
                            client?.finish()
                            return@post
                        }
                        DictationBus.setPhase(DictationPhase.Recording)
                        val target = client ?: return@post
                        val audio = PcmRecorder(
                            onChunk = { data, length -> target.sendAudio(data, 0, length) },
                            onError = { message -> handler.post { fail(message) } },
                        )
                        recorder = audio
                        if (!audio.start()) {
                            fail("Could not start recording.")
                        }
                    }
                }

                override fun onPartial(text: String) {
                    DictationBus.setPartial(text)
                }

                override fun onFinished(text: String) {
                    handler.post { completeSession(text) }
                }

                override fun onError(message: String) {
                    handler.post { fail(message) }
                }
            },
        )
        client = realtime
        realtime.connect()
    }

    private fun stopDictation() {
        if (delivered) return
        val realtime = client
        if (realtime == null) {
            finishSession("")
            return
        }

        DictationBus.setPhase(DictationPhase.Finalizing)
        pendingStop = true
        recorder?.stop()
        recorder = null

        if (realtime.isOpen) {
            realtime.finish()
        } else {
            val text = realtime.snapshot()
            realtime.cancel()
            client = null
            finishSession(text)
            return
        }

        handler.postDelayed({
            if (delivered) return@postDelayed
            val fallback = client?.snapshot().orEmpty()
            client?.cancel()
            client = null
            finishSession(fallback)
        }, FINALIZE_TIMEOUT_MS)
    }

    private fun cancelDictation() {
        delivered = true
        cleaning = false
        cleanup?.cancel()
        cleanup = null
        recorder?.stop()
        recorder = null
        client?.cancel()
        client = null
        DictationBus.reset()
        teardown()
    }

    private fun completeSession(text: String) {
        if (delivered) return
        val settings = SettingsStore.load(this)
        if (!settings.smartDictation ||
            text.isBlank() ||
            settings.geminiApiKey.isBlank()
        ) {
            finishSession(text)
            return
        }

        // The STT result is in. Hold the foreground service open while
        // Gemini cleans the text, and fall back to the raw transcript if
        // cleanup fails, so a dictionary word or a name is never lost.
        delivered = true
        cleaning = true
        recorder?.stop()
        recorder = null
        client?.cancel()
        client = null
        handler.removeCallbacksAndMessages(null)
        DictationBus.setPhase(DictationPhase.Finalizing)
        DictationBus.setPartial("")

        val cleaner = GeminiCleanupClient(settings.geminiApiKey)
        cleanup = cleaner
        cleaner.clean(text) { result ->
            handler.post {
                if (!cleaning) return@post
                cleaning = false
                cleanup = null
                DictationBus.complete(result.getOrDefault(text))
                teardown()
            }
        }
    }

    private fun fail(message: String) {
        if (delivered) return
        delivered = true
        recorder?.stop()
        recorder = null
        client?.cancel()
        client = null
        DictationBus.fail(message)
        Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
        NotificationHelper.notifyError(this, message)
        teardown()
    }

    private fun finishSession(text: String) {
        if (delivered) return
        delivered = true
        recorder?.stop()
        recorder = null
        client?.cancel()
        client = null
        DictationBus.complete(text)
        teardown()
    }

    private fun teardown() {
        handler.removeCallbacksAndMessages(null)
        pendingStop = false
        releaseWakeLock()
        if (inForeground) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            inForeground = false
        }
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RebelYell::dictation").apply {
            setReferenceCounted(false)
            acquire(10 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) it.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        cleaning = false
        cleanup?.cancel()
        cleanup = null
        handler.removeCallbacksAndMessages(null)
        recorder?.stop()
        recorder = null
        client?.cancel()
        client = null
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.rebelyell.action.START_DICTATION"
        const val ACTION_STOP = "com.rebelyell.action.STOP_DICTATION"
        const val ACTION_CANCEL = "com.rebelyell.action.CANCEL_DICTATION"
        private const val FINALIZE_TIMEOUT_MS = 6_000L

        fun start(context: Context) {
            val intent = Intent(context, DictationService::class.java).setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, DictationService::class.java).setAction(ACTION_STOP),
            )
        }

        fun cancel(context: Context) {
            context.startService(
                Intent(context, DictationService::class.java).setAction(ACTION_CANCEL),
            )
        }
    }
}
