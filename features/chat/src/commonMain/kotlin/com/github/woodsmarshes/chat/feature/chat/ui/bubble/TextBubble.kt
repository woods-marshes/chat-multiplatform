package com.github.woodsmarshes.chat.feature.chat.ui.bubble

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.model.FormattingEntity
import com.github.woodsmarshes.chat.core.model.TextContent
import com.github.woodsmarshes.chat.core.model.presentation.MessageState
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.LocalBubbleColors
import com.github.woodsmarshes.chat.core.ui.theme.LocalBubbleShapes

@Composable
fun TextBubble(
    content: TextContent,
    isOwnMessage: Boolean,
    sendStatus: MessageState,
    modifier: Modifier = Modifier,
    formatter: MessageFormatter = rememberFormatter(),
    onRetry: (() -> Unit)? = null,
    interactive: Boolean = true,
) {
    val bubbleColors = LocalBubbleColors.current
    val bubbleShapes = LocalBubbleShapes.current

    val bgColor = if (isOwnMessage) bubbleColors.ownBackground else bubbleColors.otherBackground
    val textColor = if (isOwnMessage) bubbleColors.ownContent else bubbleColors.otherContent
    val linkColor = if (isOwnMessage) bubbleColors.ownContent else bubbleColors.inputSendIconTint
    val shape = if (isOwnMessage) bubbleShapes.ownBubble else bubbleShapes.otherBubble

    val articleUrl =
        (content.entities.singleOrNull() as? FormattingEntity.Url)?.url?.takeIf { url ->
            content.text == "Shared article\n$url" && (url.startsWith("https://") || url.startsWith("http://")) &&
                articleShareFragment.matches(url.substringAfter('#', ""))
        }
    if (interactive && articleUrl != null && formatter.onUrlClicked != null) {
        Column(
            modifier
                .clip(shape)
                .background(bgColor)
                .clickable { formatter.onUrlClicked.invoke(articleUrl) }
                .padding(12.dp),
        ) {
            BasicText(
                LocalStrings.current.sharedArticleLabel,
                style = LocalTextStyle.current.copy(color = textColor, fontWeight = FontWeight.SemiBold),
            )
            BasicText(LocalStrings.current.openSharedArticle, style = LocalTextStyle.current.copy(color = linkColor))
        }
        return
    }

    val annotatedText =
        remember(content.text, content.entities, textColor, linkColor) {
            formatter.buildRichText(content.text, content.entities, textColor, linkColor)
        }

    val textStyle = LocalTextStyle.current.copy(fontSize = 15.sp, lineHeight = 22.sp, color = textColor)

    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val combinedModifier =
        modifier
            .clip(shape)
            .background(bgColor)
            .then(
                if (interactive && sendStatus is MessageState.SendFailed && onRetry != null) {
                    Modifier.clickable { onRetry() }
                } else {
                    Modifier
                },
            ).then(
                if (interactive && needsClickHandling(annotatedText)) {
                    Modifier.pointerInput(formatter) {
                        detectTapGestures { tapOffset ->
                            val layout = textLayoutResult ?: return@detectTapGestures
                            val position = layout.getOffsetForPosition(tapOffset)
                            if (position != -1) {
                                handleAnnotationClick(annotatedText, position, formatter)
                            }
                        }
                    }
                } else {
                    Modifier
                },
            ).padding(horizontal = 12.dp, vertical = 8.dp)

    BasicText(
        text = annotatedText,
        style = textStyle,
        modifier = combinedModifier,
        onTextLayout = { textLayoutResult = it },
    )
}

private fun needsClickHandling(text: AnnotatedString): Boolean =
    text.getStringAnnotations(ANNOTATION_URL, 0, text.length).isNotEmpty() ||
        text.getStringAnnotations(ANNOTATION_MENTION, 0, text.length).isNotEmpty() ||
        text.getStringAnnotations(ANNOTATION_HASHTAG, 0, text.length).isNotEmpty()

private fun handleAnnotationClick(
    text: AnnotatedString,
    position: Int,
    formatter: MessageFormatter,
) {
    text
        .getStringAnnotations(ANNOTATION_URL, position, position)
        .firstOrNull()
        ?.item
        ?.let { formatter.onUrlClicked?.invoke(it) }
    text
        .getStringAnnotations(ANNOTATION_MENTION, position, position)
        .firstOrNull()
        ?.item
        ?.let { formatter.onMentionClicked?.invoke(it) }
    text
        .getStringAnnotations(ANNOTATION_HASHTAG, position, position)
        .firstOrNull()
        ?.item
        ?.let { formatter.onHashtagClicked?.invoke(it) }
}

@Composable
fun rememberFormatter(
    onMentionClicked: ((userId: String) -> Unit)? = null,
    onUrlClicked: ((url: String) -> Unit)? = null,
    onHashtagClicked: ((tag: String) -> Unit)? = null,
): MessageFormatter =
    remember(onMentionClicked, onUrlClicked, onHashtagClicked) {
        MessageFormatter(
            onMentionClicked = onMentionClicked,
            onUrlClicked = onUrlClicked,
            onHashtagClicked = onHashtagClicked,
        )
    }

private val articleShareFragment = Regex("/(?:articles/[0-9a-f-]{36}|spaces/[0-9a-f-]{36}/public/[0-9a-f-]{36})")
