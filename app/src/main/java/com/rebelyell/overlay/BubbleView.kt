package com.rebelyell.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.core.content.ContextCompat
import com.rebelyell.R
import kotlin.math.abs
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class BubbleView(
    context: Context,
    private val windowManager: WindowManager,
    private val params: WindowManager.LayoutParams,
) : FrameLayout(context) {

    enum class State { IDLE, CONNECTING, RECORDING, FINALIZING, ERROR }

    var onTap: (() -> Unit)? = null
    var onLongPress: (() -> Unit)? = null

    private val bubble = FrameLayout(context)
    private val icon = ImageView(context)
    private val progress = ProgressBar(context)
    private val handler = Handler(Looper.getMainLooper())
    private val touchSlop = (resources.displayMetrics.density * 8).roundToInt()
    private val edgeMargin = dp(8)

    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false
    private var longPressed = false
    private var pulse: ValueAnimator? = null
    private var state = State.IDLE
    private var smartMode = false

    private val longPressRunnable = Runnable {
        longPressed = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onLongPress?.invoke()
    }

    init {
        // The window matches the circle exactly: no shadow margin, so no
        // invisible touch halo around the bubble.
        layoutParams = LayoutParams(dp(SIZE_DP), dp(SIZE_DP), Gravity.CENTER)
        clipChildren = false
        clipToPadding = false

        bubble.layoutParams = LayoutParams(dp(SIZE_DP), dp(SIZE_DP), Gravity.CENTER)
        bubble.background = ContextCompat.getDrawable(context, R.drawable.bg_bubble_idle)
        addView(bubble)

        icon.layoutParams = LayoutParams(dp(24), dp(24), Gravity.CENTER)
        icon.setImageResource(R.drawable.ic_mic)
        icon.contentDescription = "Rebel Yell dictation"
        bubble.addView(icon)

        progress.layoutParams = LayoutParams(dp(24), dp(24), Gravity.CENTER)
        progress.indeterminateDrawable?.setTint(
            ContextCompat.getColor(context, android.R.color.white),
        )
        progress.visibility = View.GONE
        bubble.addView(progress)

        isClickable = true
        isFocusable = false
        contentDescription = "Rebel Yell dictation bubble"
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        setState(State.IDLE)
    }

    /** Smart dictation gets a peach idle bubble instead of the dark grey one. */
    fun setSmartMode(enabled: Boolean) {
        if (smartMode == enabled) return
        smartMode = enabled
        if (state == State.IDLE) {
            applyIdleBackground()
            contentDescription = idleDescription()
        }
    }

    private fun applyIdleBackground() {
        bubble.setBackgroundResource(
            if (smartMode) R.drawable.bg_bubble_smart_idle else R.drawable.bg_bubble_idle,
        )
    }

    private fun idleDescription(): String =
        if (smartMode) "Start smart dictation" else "Start dictation"

    fun setState(newState: State) {
        if (state == newState) return
        state = newState
        when (newState) {
            State.IDLE -> {
                applyIdleBackground()
                icon.setImageResource(R.drawable.ic_mic)
                icon.visibility = View.VISIBLE
                progress.visibility = View.GONE
                stopPulse()
            }

            State.CONNECTING, State.FINALIZING -> {
                bubble.setBackgroundResource(R.drawable.bg_bubble_processing)
                icon.visibility = View.GONE
                progress.visibility = View.VISIBLE
                stopPulse()
            }

            State.RECORDING -> {
                bubble.setBackgroundResource(R.drawable.bg_bubble_recording)
                icon.setImageResource(R.drawable.ic_stop)
                icon.visibility = View.VISIBLE
                progress.visibility = View.GONE
                startPulse()
            }

            State.ERROR -> {
                bubble.setBackgroundResource(R.drawable.bg_bubble_error)
                icon.setImageResource(R.drawable.ic_mic)
                icon.visibility = View.VISIBLE
                progress.visibility = View.GONE
                stopPulse()
            }
        }
        contentDescription = when (newState) {
            State.IDLE -> idleDescription()
            State.CONNECTING -> "Connecting to Soniox"
            State.RECORDING -> "Stop dictation"
            State.FINALIZING -> "Finishing transcript"
            State.ERROR -> "Dictation error"
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startX = params.x
                startY = params.y
                moved = false
                longPressed = false
                handler.postDelayed(longPressRunnable, 550)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!moved && abs(dx) + abs(dy) > touchSlop) {
                    moved = true
                    handler.removeCallbacks(longPressRunnable)
                }
                if (moved) {
                    params.x = (startX + dx).roundToInt()
                    params.y = (startY + dy).roundToInt()
                    clamp()
                    windowManager.updateViewLayout(this, params)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                if (moved) {
                    snapToEdge()
                } else if (!longPressed) {
                    performClick()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onTap?.invoke()
        return super.performClick()
    }

    private fun snapToEdge() {
        val screenWidth = resources.displayMetrics.widthPixels
        val target = if (params.x + width / 2 < screenWidth / 2) {
            edgeMargin
        } else {
            screenWidth - width - edgeMargin
        }
        ValueAnimator.ofInt(params.x, target).apply {
            duration = 180
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                params.x = it.animatedValue as Int
                if (isAttachedToWindow) {
                    windowManager.updateViewLayout(this@BubbleView, params)
                }
            }
            start()
        }
    }

    private fun clamp() {
        val metrics = resources.displayMetrics
        val maxX = metrics.widthPixels - width
        val maxY = metrics.heightPixels - height
        params.x = params.x.coerceIn(0, maxX.coerceAtLeast(0))
        params.y = params.y.coerceIn(0, maxY.coerceAtLeast(0))
    }

    private fun startPulse() {
        stopPulse()
        pulse = ValueAnimator.ofFloat(1f, 1.07f).apply {
            duration = 650
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener {
                val scale = it.animatedValue as Float
                bubble.scaleX = scale
                bubble.scaleY = scale
            }
            start()
        }
    }

    private fun stopPulse() {
        pulse?.cancel()
        pulse = null
        bubble.scaleX = 1f
        bubble.scaleY = 1f
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(longPressRunnable)
        stopPulse()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    companion object {
        /** Visible circle size; also the overlay window and touch size. */
        const val SIZE_DP = 56

        fun createParams(): WindowManager.LayoutParams =
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 500
            }
    }
}
