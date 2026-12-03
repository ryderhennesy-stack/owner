package com.vbrowser.vpnclient

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.util.TypedValue
import android.widget.Switch
import androidx.appcompat.app.AppCompatActivity

/**
 * Переключатель дизайна приложения. Темы задаются стилями с theme-атрибутами
 * (attrs.xml), применяются через setTheme() ДО super.onCreate().
 *
 * Единый список тем [choices]: идентификатор, название, стиль, длительность анимаций
 * и геометрия переключателя. Фактически применённая тема определяется окном по
 * атрибуту themePreset — это позволяет надёжно detectить расхождение при возврате
 * с другого экрана и пересоздавать Activity.
 */
object ThemeKit {
    const val THEME_IOS = "ios"
    const val THEME_BELLE = "belle"
    const val THEME_GLASS = "glass"
    const val THEME_FALLS = "falls"
    const val THEME_WINX = "winx"
    const val THEME_TIKTOK = "tiktok"
    const val THEME_MEDKID = "medkid"
    const val THEME_FTAG = "ftag"
    const val THEME_ONEUI = "oneui"
    const val THEME_HYPEROS = "hyperos"
    const val THEME_GOOGLE = "google"
    const val THEME_WP = "wp"
    const val THEME_WIN = "win11"
    const val THEME_LINUX = "linux"
    const val THEME_CLEAR = "clear"

    private const val PREFS = "xvpn_theme"
    private const val KEY_THEME = "theme"

    /** Описание темы: идентификатор, ресурс названия, стиль, анимация, геометрия Switch. */
    data class ThemeDef(
        val id: String,
        val labelRes: Int,
        val styleRes: Int,
        val animMs: Long,
        val wideSwitch: Boolean,
        val squareSwitch: Boolean
    )

    /** Единый список тем — используется в настройках и в начальном выборе. */
    val choices: List<ThemeDef> = listOf(
        ThemeDef(THEME_IOS, R.string.theme_ios, R.style.Theme_VpnClient, 250, false, false),
        ThemeDef(THEME_BELLE, R.string.theme_belle, R.style.Theme_VpnClient_Belle, 210, false, false),
        ThemeDef(THEME_GLASS, R.string.theme_glass, R.style.Theme_VpnClient_Glass, 340, true, false),
        ThemeDef(THEME_FALLS, R.string.theme_falls, R.style.Theme_VpnClient_Falls, 280, false, false),
        ThemeDef(THEME_WINX, R.string.theme_winx, R.style.Theme_VpnClient_Winx, 300, false, false),
        ThemeDef(THEME_TIKTOK, R.string.theme_tiktok, R.style.Theme_VpnClient_TikTok, 180, false, false),
        ThemeDef(THEME_MEDKID, R.string.theme_medkid, R.style.Theme_VpnClient_Medkid, 270, false, false),
        ThemeDef(THEME_FTAG, R.string.theme_ftag, R.style.Theme_VpnClient_Ftag, 155, false, true),
        ThemeDef(THEME_ONEUI, R.string.theme_oneui, R.style.Theme_VpnClient_OneUi, 270, false, false),
        ThemeDef(THEME_HYPEROS, R.string.theme_hyperos, R.style.Theme_VpnClient_HyperOs, 300, false, false),
        ThemeDef(THEME_GOOGLE, R.string.theme_google, R.style.Theme_VpnClient_Google, 225, false, false),
        ThemeDef(THEME_WP, R.string.theme_wp, R.style.Theme_VpnClient_Metro, 155, false, true),
        ThemeDef(THEME_WIN, R.string.theme_win, R.style.Theme_VpnClient_Win11, 250, false, false),
        ThemeDef(THEME_LINUX, R.string.theme_linux, R.style.Theme_VpnClient_Linux, 210, false, true),
        ThemeDef(THEME_CLEAR, R.string.theme_clear, R.style.Theme_VpnClient_Clear, 205, false, false)
    )

    fun def(id: String): ThemeDef = choices.firstOrNull { it.id == id } ?: choices.first()

    fun current(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_THEME, THEME_IOS) ?: THEME_IOS

    fun setTheme(context: Context, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME, value).apply()
    }

    /** Вызвать ДО super.onCreate() в каждой Activity. */
    fun apply(activity: AppCompatActivity) {
        activity.setTheme(def(current(activity)).styleRes)
    }

    /** Идентификатор темы, реально применённой к окну (по атрибуту themePreset). */
    fun appliedTheme(activity: AppCompatActivity): String =
        runCatching { resolveAttr(activity, R.attr.themePreset).string.toString() }
            .getOrDefault(THEME_IOS)

    /** Вызывать в onResume: true — сохранённая тема не совпадает с применённой, нужен recreate(). */
    fun needsRecreate(activity: AppCompatActivity): Boolean =
        appliedTheme(activity) != current(activity)

    fun isClear(context: Context): Boolean = current(context) == THEME_CLEAR

    /** Длительность анимаций темы (мс). При отключённых системных анимациях вернётся 0. */
    fun animMs(context: Context): Long {
        if (systemAnimationsOff(context)) return 0L
        return def(current(context)).animMs
    }

    /** Геометрия нижней навигации: true — плавающая капсула (pill), false — плоская панель. */
    fun floatingNavigation(context: Context): Boolean =
        runCatching { resolveAttr(context, R.attr.themeNavStyle).string.toString() == "pill" }
            .getOrDefault(true)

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

    /** Шрифт темы (для программных TextView): "sans-serif-condensed", "monospace" и т.п. */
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

    fun themeLabel(id: String, context: Context): String =
        context.getString(def(id).labelRes)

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
     * Применяет к Switch кожу темы: дорожка и бегунок рисуются программно.
     * Перетаскивание, нажатия, фокус и TalkBack остаются системными.
     * Возвращает drawable дорожки — его цвет анимируется в ThemeMotion.
     */
    fun styleSwitch(activity: AppCompatActivity, switch: Switch): GradientDrawable {
        val themeDef = def(current(activity))
        val accent = accent(activity)
        val surface = onSurface(activity)
        val wide = themeDef.wideSwitch
        val square = themeDef.squareSwitch

        val trackW = dp(activity, if (wide) 60 else 48)
        val trackH = dp(activity, if (wide) 33 else 28)
        val thumbSize = trackH - dp(activity, 6)
        val radius: Float = if (square) dp(activity, 4).toFloat() else trackH / 2f

        val track = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setCornerRadii(FloatArray(8) { radius })
            setColor(if (switch.isChecked) blend(accent, surface, 0.75f) else onSurfaceAlpha(activity, 0x33))
            setSize(trackW, trackH)
        }
        val trackInset = InsetDrawable(track, dp(activity, 6), 0, dp(activity, 6), 0)

        val thumbBody = GradientDrawable().apply {
            shape = if (square) GradientDrawable.RECTANGLE else GradientDrawable.OVAL
            cornerRadius = if (square) dp(activity, 3).toFloat() else thumbSize / 2f
            setColor(Color.WHITE)
            setSize(thumbSize, thumbSize)
        }
        val thumb: android.graphics.drawable.Drawable = if (themeDef.id == THEME_GLASS) {
            // «Линза»: стекло с холодным бликом и тонкой светлой кромкой
            val highlight = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(70, 200, 220, 255))
                setSize(thumbSize, thumbSize)
            }
            val rim = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(activity, 1), Color.argb(140, 255, 255, 255))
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
