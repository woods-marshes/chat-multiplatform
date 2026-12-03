package com.github.woodsmarshes.chat.feature.article.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun rememberArticleSystemShare(): (String) -> Boolean {
    val context = LocalContext.current
    return { url ->
        val content = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
        context.startActivity(Intent.createChooser(content, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }
}
