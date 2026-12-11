package com.rebelyell.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import com.rebelyell.MainActivity
import com.rebelyell.overlay.BubbleView
import com.rebelyell.settings.SettingsStore
import com.rebelyell.settings.isReadyToDictate
import com.rebelyell.settings.markAccessibilityServiceAlive
import com.rebelyell.settings.markAccessibilityServiceStopped
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class DictationAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var bubble: BubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleAttached = false

    private val evaluateRunnable = Runnable { evaluateCurrentFocus() }

    private val imePackages: Set<String> by lazy {
        val imm = getSystemService(InputMethodManager::class.java)
        imm.enabledInputMethodList.map { it.packageName }.toSet()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        observeDictation()
        startHeartbeat()
        // The service can be recreated while a field is already focused; no
        // focus event follows, so look at the current focus once.
        scheduleEvaluate(300)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (!SettingsStore.load(this).enabled) {
            hideBubble(force = true)
            return
        }

        val pkg = event.packageName?.toString().orEmpty()
        if (pkg == packageName) {
            // The overlay itself emits events for this package. Only hide when our
            // own app is the active window, not when the bubble changed itself.
            if (rootInActiveWindow?.packageName?.toString() == packageName) {
                hideBubble(force = true)
            }
            return
        }

        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_FOCUSED -> {
                val source = event.source
                if (source != null) {
                    evaluateNode(source)
                } else {
                    scheduleEvaluate(120)
                }
            }

            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (pkg in imePackages) {
                    // The keyboard moved; keep the bubble above it.
                    bubbleParams?.let { nudgeAboveKeyboard(it) }
                    return
                }
                scheduleEvaluate(220)
            }

            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            -> scheduleEvaluate(180)

            else -> Unit
        }
    }

    override fun onInterrupt() {
        hideBubble(force = true)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        removeBubble()
        markAccessibilityServiceStopped(this)
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Android and OEM cleaners can kill the `process` without calling
     * [onDestroy], and the system then refuses to rebind the service. The
     * heartbeat lets the UI recognise that state instead of assuming the
     * service from settings is usable.
     */
    private fun startHeartbeat() {
        scope.launch {
            while (isActive) {
                markAccessibilityServiceAlive(this@DictationAccessibilityService)
                delay(HEARTBEAT_INTERVAL_MS)
            }
        }
    }

    private fun observeDictation() {
        scope.launch {
            DictationBus.phase.collectLatest { phase ->
                when (phase) {
                    DictationPhase.Idle -> {
                        bubble?.setState(BubbleView.State.IDLE)
                        if (!hasEditableFocus()) hideBubble()
                    }

                    DictationPhase.Connecting -> {
                        showBubble()
                        bubble?.setState(BubbleView.State.CONNECTING)
                    }

                    DictationPhase.Recording -> {
                        showBubble()
                        bubble?.setState(BubbleView.State.RECORDING)
                    }

                    DictationPhase.Finalizing -> {
                        showBubble()
                        bubble?.setState(BubbleView.State.FINALIZING)
                    }

                    is DictationPhase.Error -> {
                        showBubble()
                        bubble?.setState(BubbleView.State.ERROR)
                        handler.postDelayed({
                            if (DictationBus.phase.value is DictationPhase.Error) {
                                DictationBus.reset()
                            }
                        }, 2500)
                    }
                }
            }
        }

        scope.launch {
            DictationBus.completed.collectLatest { text ->
                insertTranscript(text)
            }
        }
    }

    private fun scheduleEvaluate(delayMs: Long) {
        handler.removeCallbacks(evaluateRunnable)
        handler.postDelayed(evaluateRunnable, delayMs)
    }

    private fun evaluateCurrentFocus() {
        if (isSessionActive()) return
        val root = rootInActiveWindow
        val focused = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: root?.findFocus(AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
        if (focused != null) {
            evaluateNode(focused)
        } else {
            hideBubble()
        }
    }

    private fun evaluateNode(node: AccessibilityNodeInfo) {
        val editable = node.isEditable &&
            !node.isPassword &&
            node.isVisibleToUser &&
            node.packageName?.toString() != packageName
        if (editable) {
            showBubble()
        } else if (!isSessionActive()) {
            hideBubble()
        }
    }

    private fun hasEditableFocus(): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return node.isEditable &&
            !node.isPassword &&
            node.isVisibleToUser &&
            node.packageName?.toString() != packageName
    }

    private fun isSessionActive(): Boolean = when (DictationBus.phase.value) {
        DictationPhase.Connecting,
        DictationPhase.Recording,
        DictationPhase.Finalizing,
        -> true

        else -> false
    }

    private fun showBubble() {
        val settings = SettingsStore.load(this)
        if (!settings.enabled || !isReadyToDictate(this)) {
            hideBubble()
            return
        }
        val wm = windowManager ?: return

        val params = bubbleParams ?: BubbleView.createParams().also { bubbleParams = it }
        val view = bubble ?: BubbleView(this, wm, params).also { created ->
            created.onTap = { onBubbleTap() }
            created.onLongPress = { toggleSmartDictation() }
            bubble = created
            placeAboveKeyboard(params)
        }
        view.setSmartMode(settings.smartDictation)

        if (!bubbleAttached) {
            placeAboveKeyboard(params)
        } else {
            nudgeAboveKeyboard(params)
        }

        try {
            if (view.parent == null) {
                wm.addView(view, params)
            }
            bubbleAttached = true
            view.visibility = View.VISIBLE
        } catch (e: Exception) {
            bubbleAttached = false
            Log.e(TAG, "bubble failed", e)
            toast("Could not show the bubble: ${e.message}")
        }
    }

    /** Puts the bubble above the keyboard, on the right edge. */
    private fun placeAboveKeyboard(params: WindowManager.LayoutParams) {
        val metrics = resources.displayMetrics
        val size = dp(BubbleView.SIZE_DP)
        val top = imeTop() ?: (metrics.heightPixels * 0.58f).roundToInt()
        params.x = metrics.widthPixels - size - dp(8)
        params.y = (top - size - dp(12)).coerceAtLeast(dp(16))
    }

    /** Keeps a dragged bubble from covering the keyboard when the IME moves. */
    private fun nudgeAboveKeyboard(params: WindowManager.LayoutParams) {
        val top = imeTop() ?: return
        val size = dp(BubbleView.SIZE_DP)
        if (params.y + size > top - dp(4)) {
            params.y = (top - size - dp(12)).coerceAtLeast(dp(16))
            bubble?.let { windowManager?.updateViewLayout(it, params) }
        }
    }

    private fun imeTop(): Int? {
        val window = windows.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD
        } ?: return null
        val bounds = Rect()
        window.getBoundsInScreen(bounds)
        return bounds.top
    }

    private fun hideBubble(force: Boolean = false) {
        if (!force && isSessionActive()) return
        if (bubbleAttached) {
            bubble?.visibility = View.INVISIBLE
        }
    }

    private fun removeBubble() {
        val view = bubble ?: return
        if (bubbleAttached) {
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
                // Already detached.
            }
        }
        bubbleAttached = false
    }

    private fun onBubbleTap() {
        when (DictationBus.phase.value) {
            DictationPhase.Recording,
            DictationPhase.Connecting,
            -> DictationService.stop(this)

            DictationPhase.Finalizing -> Unit

            else -> {
                val settings = SettingsStore.load(this)
                if (settings.apiKey.isBlank()) {
                    toast("Add your Soniox API key in Rebel Yell.")
                    openApp()
                    return
                }
                if (settings.smartDictation && settings.geminiApiKey.isBlank()) {
                    toast("Add your Gemini API key in Rebel Yell for smart dictation.")
                    openApp()
                    return
                }
                if (!isReadyToDictate(this)) {
                    openApp()
                    return
                }
                if (DictationBus.phase.value is DictationPhase.Error) {
                    DictationBus.reset()
                }
                try {
                    DictationService.start(this)
                } catch (e: Exception) {
                    toast("Android blocked the microphone: ${e.message}")
                    openApp()
                }
            }
        }
    }

    /**
     * Long-press toggles smart dictation without opening the app. Settings are
     * written immediately so the next session uses the new mode.
     */
    private fun toggleSmartDictation() {
        if (isSessionActive()) return
        val settings = SettingsStore.load(this)
        val enabled = !settings.smartDictation
        if (enabled && settings.geminiApiKey.isBlank()) {
            toast("Add your Gemini API key in Rebel Yell first.")
            openApp()
            return
        }
        SettingsStore.save(this, settings.copy(smartDictation = enabled))
        bubble?.setSmartMode(enabled)
        toast(if (enabled) "Smart dictation on" else "Smart dictation off")
    }

    private fun insertTranscript(raw: String) {
        val transcript = raw.trim()
        if (transcript.isEmpty()) return

        val root = rootInActiveWindow
        val node = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (node == null || !node.isEditable || node.isPassword) {
            toast("No text field is focused.")
            return
        }

        val current = node.text?.toString().orEmpty()
        var start = node.textSelectionStart
        var end = node.textSelectionEnd
        if (start < 0 || end < 0) {
            start = current.length
            end = current.length
        }
        start = start.coerceIn(0, current.length)
        end = end.coerceIn(start, current.length)

        val before = current.substring(0, start)
        val after = current.substring(end)
        val insert = decorate(transcript, before, after)

        if (paste(node, insert)) return
        if (setText(node, before, insert, after)) return
        toast("Could not insert the transcript into this field.")
    }

    private fun paste(node: AccessibilityNodeInfo, text: String): Boolean {
        return try {
            val clipboard = getSystemService(ClipboardManager::class.java)
            clipboard.setPrimaryClip(ClipData.newPlainText("Rebel Yell transcript", text))
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        } catch (_: Exception) {
            false
        }
    }

    private fun setText(
        node: AccessibilityNodeInfo,
        before: String,
        insert: String,
        after: String,
    ): Boolean {
        val newText = before + insert + after
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                newText,
            )
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return false
        }
        val cursor = before.length + insert.length
        val selection = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, cursor)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, cursor)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selection)
        return true
    }

    private fun decorate(text: String, before: String, after: String): String {
        var result = text
        if (before.isNotEmpty() &&
            !before.last().isWhitespace() &&
            result.firstOrNull()?.isWhitespace() != true
        ) {
            result = " $result"
        }
        if (after.isNotEmpty() &&
            !after.first().isWhitespace() &&
            result.lastOrNull()?.isWhitespace() != true
        ) {
            result = "$result "
        }
        return result
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    companion object {
        private const val TAG = "RebelYellA11y"
        private const val HEARTBEAT_INTERVAL_MS = 30_000L
    }
}
