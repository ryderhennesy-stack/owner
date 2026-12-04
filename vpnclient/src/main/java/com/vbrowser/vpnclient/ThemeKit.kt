package com.vbrowser.vpnclient

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import android.widget.Switch
import androidx.appcompat.app.AppCompatActivity

/**
 * Оформление приложения: единый дизайн-скелет с двумя палитрами —
 * светлая (Clear) и тёмная (Astra Space).
 *
 * Пользователь выбирает режим: как в системе / светлая / тёмная.
 * Фактически применённая палитра определяется окном по атрибуту themePreset —
 * это позволяет надёжно замечать расхождение при возврате с другого экрана
 * (или смене системной темы) и пересоздавать Activity.
 */
object ThemeKit {
    const val MODE_SYSTEM = "system"
    const val MODE_LIGHT = "light"
    const val MODE_DARK = "dark"

    /** Единая длительность анимаций интерфейса (мс). */
    const val ANIM_MS = 240L

    private const val PREFS = "xvpn_theme"
    private const val KEY_THEME = "theme"

    /** Выбранный режим оформления: system / light / dark. */
    fun current(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_THEME, MODE_SYSTEM) ?: MODE_SYSTEM

    fun setTheme(context: Context, mode: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME, mode).apply()
    }

    /** Фактическая палитра с учётом системной темы. */
    fun resolved(context: Context): String {
        val mode = current(context)
        if (mode == MODE_LIGHT || mode == MODE_DARK) return mode
        val night = context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK
        return if (night == Configuration.UI_MODE_NIGHT_YES) MODE_DARK else MODE_LIGHT
    }

    fun isDark(context: Context): Boolean = resolved(context) == MODE_DARK

    /** Вызвать ДО super.onCreate() в каждой Activity. */
    fun apply(activity: AppCompatActivity) {
        activity.setTheme(
            if (resolved(activity) == MODE_DARK) R.style.Theme_VpnClient_Dark
            else R.style.Theme_VpnClient
        )
    }

    /** Палитра, реально применённая к окну (по атрибуту themePreset). */
    fun appliedTheme(activity: AppCompatActivity): String =
        runCatching { resolveAttr(activity, R.attr.themePreset).string.toString() }
            .getOrDefault(MODE_LIGHT)

    /** Вызывать в onResume: true — палитра не совпадает с применённой, нужен recreate(). */
    fun needsRecreate(activity: AppCompatActivity): Boolean =
        appliedTheme(activity) != resolved(activity)

    /** Длительность анимаций: 0, если системные анимации отключены. */
    fun animMs(context: Context): Long {
        if (systemAnimationsOff(context)) return 0L
        return ANIM_MS
    }

    /** Название режима оформления для настроек. */
    fun appearanceLabel(mode: String, context: Context): String = when (mode) {
        MODE_LIGHT -> context.getString(R.string.appearance_light)
        MODE_DARK -> context.getString(R.string.appearance_dark)
        else -> context.getString(R.string.appearance_system)
    }

    /** Цвет текста на акцентной подложке — выбирается по контрасту. */
    fun onAccent(context: Context): Int {
        val accent = accent(context)
        val r = Color.red(accent) / 255.0
        val g = Color.green(accent) / 255.0
        val b = Color.blue(accent) / 255.0
        val luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b
        return if (luminance > 0.6) Color.rgb(24, 26, 25) else Color.WHITE
    }

    // ---------- Доступ к атрибутам темы ----------

    private fun resolveAttr(context: Context, attr: Int): TypedValue {
        val tv = TypedValue()
        context.theme.resolveAttribute(attr, tv, true)
        return tv
    }

    fun color(context: Context, attr: Int): Int = resolveAttr(context, attr).data

    fun drawable(context: Context, attr: Int): Int = resolveAttr(context, attr).resourceId

    fun onSurface(context: Context): Int =
        color(context, com.google.android.material.R.attr.colorOnSurface)

    /** Цвет с альфой базового onSurface (для вторичного текста/разделителей). */
    fun onSurfaceAlpha(context: Context, alpha: Int): Int =
        (onSurface(context) and 0x00FFFFFF) or (alpha shl 24)

    fun accent(context: Context): Int = color(context, R.attr.themeAccent)

    /** Шрифт темы (для программных TextView). */
    fun font(context: Context): String =
        runCatching { resolveAttr(context, R.attr.themeFont).string.toString() }.getOrDefault("sans-serif")

    fun boolean(context: Context, attr: Int): Boolean =
        runCatching { resolveAttr(context, attr).data != 0 }.getOrDefault(false)

    fun dimension(context: Context, attr: Int): Int = runCatching {
        TypedValue.complexToDimensionPixelSize(resolveAttr(context, attr).data, context.resources.displayMetrics)
    }.getOrDefault(0)

    fun connected(context: Context): Int = color(context, R.attr.themeConnected)

    fun error(context: Context): Int = color(context, R.attr.themeError)

    fun card(context: Context): Int = drawable(context, R.attr.bgCard)

    fun cardSelected(context: Context): Int = drawable(context, R.attr.bgCardSelected)

    fun pill(context: Context): Int = drawable(context, R.attr.bgPill)

    fun hero(context: Context): Int = drawable(context, R.attr.bgHero)

    fun power(context: Context): Int = drawable(context, R.attr.bgPower)

    fun powerOn(context: Context): Int = drawable(context, R.attr.bgPowerOn)

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    // ---------- Переключатели (Switch) ----------

    /** Системные анимации отключены пользователем (или эмулятор без анимаций). */
    fun systemAnimationsOff(context: Context): Boolean {
        val scale = android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        )
        return scale == 0f
    }

    /**
     * Применяет к Switch кожу оформления: дорожка и бегунок рисуются программно.
     * Перетаскивание, нажатия, фокус и TalkBack остаются системными.
     * Возвращает drawable дорожки — его цвет анимируется в ThemeMotion.
     */
    fun styleSwitch(activity: AppCompatActivity, switch: Switch): GradientDrawable {
        val accent = accent(activity)
        val surface = onSurface(activity)

        val trackW = dp(activity, 48)
        val trackH = dp(activity, 28)
        val thumbSize = trackH - dp(activity, 6)
        val radius = trackH / 2f

        val track = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(if (switch.isChecked) blend(accent, surface, 0.75f) else onSurfaceAlpha(activity, 0x33))
            setSize(trackW, trackH)
        }
        val trackInset = InsetDrawable(track, dp(activity, 6), 0, dp(activity, 6), 0)

        val thumbBody = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            cornerRadius = thumbSize / 2f
            setColor(Color.WHITE)
            setSize(thumbSize, thumbSize)
        }
        val thumb: android.graphics.drawable.Drawable = if (isDark(activity)) {
            // Тёмная палитра: стеклянный бегунок с холодным бликом
            val highlight = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(60, 160, 180, 255))
                setSize(thumbSize, thumbSize)
            }
            val rim = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(activity, 1), Color.argb(120, 140, 160, 220))
                setSize(thumbSize, thumbSize)
            }
            LayerDrawable(arrayOf(thumbBody, highlight, rim))
        } else {
            thumbBody
        }

        switch.trackDrawable = trackInset
        switch.thumbDrawable = thumb
        switch.trackTintList = null
        switch.thumbTintList = null
        return track
    }

    /** Смешивает цвета: t=0 → base, t=1 → top. */
    fun blend(top: Int, base: Int, t: Float): Int {
        val inv = 1f - t
        return Color.rgb(
            (Color.red(top) * t + Color.red(base) * inv).toInt(),
            (Color.green(top) * t + Color.green(base) * inv).toInt(),
            (Color.blue(top) * t + Color.blue(base) * inv).toInt()
        )
    }
}
