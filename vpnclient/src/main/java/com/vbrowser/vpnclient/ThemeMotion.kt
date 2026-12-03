package com.vbrowser.vpnclient

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Switch
import androidx.appcompat.app.AppCompatActivity

/**
 * Движение интерфейса: реакция на нажатие, переходы между вкладками, появление
 * экранов, открытие/закрытие диалогов и отклик на смену состояния VPN.
 * Все длительности берутся из темы (ThemeKit.animMs); при отключённых системных
 * анимациях переходы происходят мгновенно.
 */
object ThemeMotion {

    /** Короткая реакция на нажатие для всех кликабельных вью в поддереве. */
    fun pressControls(root: View) {
        root.viewTreeObserver.addOnGlobalLayoutListener(object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                root.viewTreeObserver.removeOnGlobalLayoutListener(this)
                attachPress(root)
            }

            fun attachPress(view: View) {
                if (view.isClickable && view.background != null) {
                    view.setOnTouchListener { v, event ->
                        when (event.actionMasked) {
                            android.view.MotionEvent.ACTION_DOWN -> scale(v, 0.97f)
                            android.view.MotionEvent.ACTION_UP,
                            android.view.MotionEvent.ACTION_CANCEL -> scale(v, 1f)
                        }
                        false
                    }
                }
                if (view is android.view.ViewGroup) {
                    for (i in 0 until view.childCount) attachPress(view.getChildAt(i))
                }
            }
        })
    }

    private fun scale(view: View, target: Float) {
        val ms = ThemeKit.animMs(view.context).coerceAtMost(150L)
        view.animate().scaleX(target).scaleY(target).setDuration(ms).start()
    }

    /** Появление содержимого: мягкое всплытие снизу или горизонтальный сдвиг между вкладками. */
    fun enter(view: View, horizontal: Boolean = false, direction: Int = 1) {
        val ms = ThemeKit.animMs(view.context)
        if (ms <= 0L) {
            view.alpha = 1f
            view.translationY = 0f
            view.translationX = 0f
            return
        }
        if (horizontal) {
            view.translationX = direction * ThemeKit.dp(view.context, 24).toFloat()
            view.translationY = 0f
        } else {
            view.translationY = ThemeKit.dp(view.context, 18).toFloat()
            view.translationX = 0f
        }
        view.alpha = 0f
        view.animate()
            .translationX(0f)
            .translationY(0f)
            .alpha(1f)
            .setDuration(ms)
            .setInterpolator(DecelerateInterpolator(1.4f))
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    view.translationX = 0f
                    view.translationY = 0f
                    view.alpha = 1f
                    view.animate().setListener(null)
                }
            })
            .start()
    }

    /** Сброс transform'ов появления (для скрываемых вкладок). */
    fun resetEntry(view: View) {
        view.animate().cancel()
        view.translationX = 0f
        view.translationY = 0f
        view.alpha = 1f
    }

    /** Подсветка активной вкладки навигации: скруглённая подложка появляется/уходит. */
    fun selectTab(container: View, active: Boolean, moving: Boolean) {
        val ms = if (moving) ThemeKit.animMs(container.context) else 0L
        val current = container.background
        if (current is GradientDrawable) {
            animateDrawableColor(current, current.color?.defaultColor
                ?: ThemeKit.onSurfaceAlpha(container.context, 0x00), if (active)
                ThemeKit.onSurfaceAlpha(container.context, 0x14)
            else ThemeKit.onSurfaceAlpha(container.context, 0x00), ms)
        }
    }

    /** Отклик на смену состояния VPN: короткий «пульс» иконки/индикатора. */
    fun respond(view: View?) {
        if (view == null) return
        val ms = ThemeKit.animMs(view.context).coerceAtMost(260L)
        if (ms <= 0L) return
        ObjectAnimator.ofFloat(view, View.SCALE_X, 1f, 1.18f, 1f).apply { duration = ms }.start()
        ObjectAnimator.ofFloat(view, View.SCALE_Y, 1f, 1.18f, 1f).apply { duration = ms }.start()
    }

    /** Появление/скрытие диалога: появление карточки и затухание фона. */
    fun applyDialogMotion(dialog: android.app.Dialog, context: android.content.Context) {
        val window = dialog.window ?: return
        val ms = ThemeKit.animMs(context)
        val root = window.decorView
        dialog.setOnShowListener {
            if (ms > 0L) {
                root.alpha = 0f
                root.scaleX = 0.94f
                root.scaleY = 0.94f
                root.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(ms)
                    .setInterpolator(DecelerateInterpolator(1.5f)).start()
            } else {
                root.alpha = 1f
                root.scaleX = 1f
                root.scaleY = 1f
            }
        }
        dialog.setOnDismissListener {
            if (ms > 0L) {
                root.animate().alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(ms / 2).start()
            }
        }
    }

    /** Анимация цвета дорожки Switch при переключении. */
    fun animateTrack(activity: AppCompatActivity, switch: Switch, track: GradientDrawable, checked: Boolean) {
        val accent = ThemeKit.accent(activity)
        val surface = ThemeKit.onSurface(activity)
        val from = track.color?.defaultColor ?: return
        val to = if (checked) ThemeKit.blend(accent, surface, 0.75f)
        else ThemeKit.onSurfaceAlpha(activity, 0x33)
        val ms = ThemeKit.animMs(activity).coerceAtMost(200L)
        if (ms <= 0L) {
            track.setColor(to)
            return
        }
        ValueAnimator.ofArgb(from, to).apply {
            duration = ms
            addUpdateListener { track.setColor(it.animatedValue as Int) }
            start()
        }
    }

    private fun animateDrawableColor(
        drawable: GradientDrawable,
        from: Int,
        to: Int,
        ms: Long
    ) {
        if (ms <= 0L) {
            drawable.setColor(to)
            return
        }
        ValueAnimator.ofArgb(from, to).apply {
            duration = ms
            addUpdateListener { drawable.setColor(it.animatedValue as Int) }
            start()
        }
    }
}
