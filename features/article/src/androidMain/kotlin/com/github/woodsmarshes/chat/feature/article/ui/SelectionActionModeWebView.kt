package com.github.woodsmarshes.chat.feature.article.ui

import android.content.Context
import android.view.ActionMode
import android.view.Menu
import android.view.MenuInflater
import android.view.View
import android.webkit.WebView
import android.widget.PopupMenu

// Chromium clears the selection when startActionMode returns null, so return a hidden mode
// that keeps its selection and text handles but never attaches a floating toolbar.
internal class SelectionActionModeWebView(
    context: Context,
) : WebView(context) {
    override fun startActionMode(
        callback: ActionMode.Callback?,
        type: Int,
    ): ActionMode? {
        callback ?: return null
        return SuppressedActionMode(context, callback)
    }
}

private class SuppressedActionMode(
    private val context: Context,
    private val callback: ActionMode.Callback,
) : ActionMode() {
    private val actionMenu: Menu by lazy { PopupMenu(context, null).menu }
    private var finished = false

    init {
        setType(TYPE_FLOATING)
    }

    override fun finish() {
        if (finished) return
        finished = true
        callback.onDestroyActionMode(this)
    }

    override fun getMenu(): Menu = actionMenu

    override fun getMenuInflater(): MenuInflater = MenuInflater(context)

    override fun getTitle(): CharSequence? = null

    override fun getSubtitle(): CharSequence? = null

    override fun getCustomView(): View? = null

    override fun setTitle(title: CharSequence?) {}

    override fun setTitle(resId: Int) {}

    override fun setSubtitle(subtitle: CharSequence?) {}

    override fun setSubtitle(resId: Int) {}

    override fun setCustomView(view: View?) {}

    override fun invalidate() {}
}
