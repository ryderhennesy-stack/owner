package com.vbrowser.vpnclient

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.widget.RemoteViews
import app.siberia.vpn.MainActivity
import app.siberia.vpn.R
import app.siberia.vpn.bg.VpnState
import app.siberia.vpn.bg.VpnStatus

/** Виджет: одна кнопка — включить/выключить VPN. */
class VpnToggleWidget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views(context)) }
    }

    private fun views(context: Context): RemoteViews {
        val intent = Intent(context, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val views = RemoteViews(context.packageName, R.layout.widget_vpn_toggle)
        views.setOnClickPendingIntent(R.id.widget_button, pending)
        return views
    }

    private companion object {
        const val REQUEST_CODE = 1001
    }
}
