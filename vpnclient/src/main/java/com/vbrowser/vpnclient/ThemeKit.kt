package com.vbrowser.vpnclient

import android.content.Context
import android.util.TypedValue
import androidx.appcompat.app.AppCompatActivity

/**
 * Переключатель дизайна приложения. Темы задаются стилями с theme-атрибутами
 * (attrs.xml), применяются через setTheme() ДО super.onCreate().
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

    private const val PREFS = "xvpn_theme"
    private const val KEY_THEME = "theme"

    @Volatile
    private var applied: String? = null

    private fun styles(): Map<String, Int> = mapOf(
        THEME_IOS to R.style.Theme_VpnClient,
        THEME_BELLE to R.style.Theme_VpnClient_Belle,
        THEME_GLASS to R.style.Theme_VpnClient_Glass,
        THEME_FALLS to R.style.Theme_VpnClient_Falls,
        THEME_WINX to R.style.Theme_VpnClient_Winx,
        THEME_TIKTOK to R.style.Theme_VpnClient_TikTok,
        THEME_MEDKID to R.style.Theme_VpnClient_Medkid,
        THEME_FTAG to R.style.Theme_VpnClient_Ftag,
        THEME_ONEUI to R.style.Theme_VpnClient_OneUi,
        THEME_HYPEROS to R.style.Theme_VpnClient_HyperOs,
        THEME_GOOGLE to R.style.Theme_VpnClient_Google,
        THEME_WP to R.style.Theme_VpnClient_Metro,
        THEME_WIN to R.style.Theme_VpnClient_Win11,
        THEME_LINUX to R.style.Theme_VpnClient_Linux
    )

    fun current(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_THEME, THEME_IOS) ?: THEME_IOS

    fun setTheme(context: Context, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME, value).apply()
    }

    /** Вызывать ДО super.onCreate() в каждой Activity. */
    fun apply(activity: AppCompatActivity) {
        val value = current(activity)
        activity.setTheme(styles()[value] ?: R.style.Theme_VpnClient)
        applied = value
    }

    /** Вызывать в onResume: true — тема сменилась, нужен recreate(). */
    fun needsRecreate(activity: AppCompatActivity): Boolean {
        val value = current(activity)
        return applied != null && applied != value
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

    fun themeLabel(value: String, context: Context): String = when (value) {
        THEME_BELLE -> context.getString(R.string.theme_belle)
        THEME_GLASS -> context.getString(R.string.theme_glass)
        THEME_FALLS -> context.getString(R.string.theme_falls)
        THEME_WINX -> context.getString(R.string.theme_winx)
        THEME_TIKTOK -> context.getString(R.string.theme_tiktok)
        THEME_MEDKID -> context.getString(R.string.theme_medkid)
        THEME_FTAG -> context.getString(R.string.theme_ftag)
        THEME_ONEUI -> context.getString(R.string.theme_oneui)
        THEME_HYPEROS -> context.getString(R.string.theme_hyperos)
        THEME_GOOGLE -> context.getString(R.string.theme_google)
        THEME_WP -> context.getString(R.string.theme_wp)
        THEME_WIN -> context.getString(R.string.theme_win)
        THEME_LINUX -> context.getString(R.string.theme_linux)
        else -> context.getString(R.string.theme_ios)
    }
}
