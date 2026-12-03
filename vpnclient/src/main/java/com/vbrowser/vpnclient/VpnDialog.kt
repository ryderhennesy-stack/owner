package com.vbrowser.vpnclient

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat

/**
 * Собственный диалог приложения: карточка в стиле активной темы, свои кнопки и списки.
 * Заменяет системный AlertDialog, который в Material3-темах выглядел чужеродно
 * и некорректно рендерил комбинации "текст + список выбора".
 */
class VpnDialog(context: Context) : Dialog(context) {

    class Builder(private val context: Context) {
        private var title: CharSequence = ""
        private var message: CharSequence? = null
        private var contentView: View? = null
        private var items: Array<out String>? = null
        private var checkedItem = -1
        private var itemAction: ((VpnDialog, Int) -> Unit)? = null
        private var positiveText: CharSequence? = null
        private var positiveAction: ((VpnDialog, Int) -> Unit)? = null
        private var negativeText: CharSequence? = null
        private var negativeAction: ((VpnDialog, Int) -> Unit)? = null
        private var cancelable = true

        fun setTitle(value: CharSequence): Builder = apply { title = value }

        fun setMessage(value: CharSequence): Builder = apply { message = value }

        fun setView(value: View): Builder = apply { contentView = value }

        fun setItems(values: Array<out String>, action: (VpnDialog, Int) -> Unit): Builder =
            apply { items = values; checkedItem = -1; itemAction = action }

        fun setSingleChoiceItems(
            values: Array<out String>,
            checked: Int,
            action: (VpnDialog, Int) -> Unit
        ): Builder = apply { items = values; checkedItem = checked; itemAction = action }

        fun setPositiveButton(text: CharSequence, action: ((VpnDialog, Int) -> Unit)?): Builder =
            apply { positiveText = text; positiveAction = action }

        fun setNegativeButton(text: CharSequence, action: ((VpnDialog, Int) -> Unit)?): Builder =
            apply { negativeText = text; negativeAction = action }

        fun setCancelable(value: Boolean): Builder = apply { cancelable = value }

        fun create(): VpnDialog = build()

        fun show(): VpnDialog = build().also { it.show() }

        private fun dp(value: Int): Int =
            (value * context.resources.displayMetrics.density).toInt()

        private fun build(): VpnDialog {
            val dialog = VpnDialog(context)
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
            dialog.setCancelable(cancelable)

            val root = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = ContextCompat.getDrawable(context, ThemeKit.card(context))
                val pad = dp(22)
                setPadding(pad, pad, pad, dp(14))
            }

            if (title.isNotBlank()) {
                root.addView(TextView(context).apply {
                    text = title
                    textSize = 18f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(ThemeKit.onSurface(context))
                    setPadding(0, 0, 0, dp(10))
                })
            }

            val hasBody = message != null || contentView != null || !items.isNullOrEmpty()
            if (hasBody) {
                val scroll = ScrollView(context).apply {
                    isVerticalScrollBarEnabled = false
                }
                val body = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                }
                if (!message.isNullOrBlank()) {
                    body.addView(TextView(context).apply {
                        text = message
                        textSize = 15f
                        setTextColor(ThemeKit.onSurfaceAlpha(context, 0xCC))
                        setPadding(0, 0, 0, dp(14))
                    })
                }
                contentView?.let { body.addView(it) }
                items?.forEachIndexed { index, label ->
                    body.addView(buildItemRow(dialog, index, label))
                }
                scroll.addView(body)
                root.addView(scroll, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }

            val buttons = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            negativeText?.let { text ->
                buttons.addView(buildButton(text, ThemeKit.onSurfaceAlpha(context, 0x99), Typeface.NORMAL) {
                    negativeAction?.invoke(dialog, DialogInterface.BUTTON_NEGATIVE)
                    if (negativeAction == null) dialog.dismiss()
                })
            }
            positiveText?.let { text ->
                buttons.addView(buildButton(text, ThemeKit.accent(context), Typeface.BOLD) {
                    positiveAction?.invoke(dialog, DialogInterface.BUTTON_POSITIVE)
                    if (positiveAction == null) dialog.dismiss()
                })
            }
            if (buttons.childCount > 0) {
                root.addView(buttons, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(16), 0, 0) })
            }

            dialog.setContentView(root)
            dialog.window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                val lp = attributes
                lp.width = (context.resources.displayMetrics.widthPixels * 0.88f).toInt()
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                attributes = lp
            }
            // Появление/скрытие карточки в темпе темы (мгновенно без анимаций системы).
            ThemeMotion.applyDialogMotion(dialog, context)
            return dialog
        }

        private fun buildItemRow(dialog: VpnDialog, index: Int, label: String): TextView {
            val isSelected = index == checkedItem
            return TextView(context).apply {
                text = if (isSelected) "\u2713  $label" else label
                textSize = 16f
                setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(
                    if (isSelected) ThemeKit.accent(context) else ThemeKit.onSurface(context)
                )
                setPadding(dp(16), dp(13), dp(16), dp(13))
                background = if (isSelected) {
                    ContextCompat.getDrawable(context, ThemeKit.cardSelected(context))
                } else {
                    ContextCompat.getDrawable(context, ThemeKit.pill(context))
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(3), 0, dp(3)) }
                setOnClickListener {
                    itemAction?.invoke(dialog, index)
                    dialog.dismiss()
                }
            }
        }

        private fun buildButton(
            text: CharSequence,
            color: Int,
            style: Int,
            onClick: () -> Unit
        ): TextView = TextView(context).apply {
            this.text = text
            textSize = 15f
            setTypeface(null, style)
            setTextColor(color)
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(10), dp(20), dp(10))
            background = ContextCompat.getDrawable(context, ThemeKit.pill(context))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(8), 0, 0, 0) }
            setOnClickListener { onClick() }
        }
    }
}
