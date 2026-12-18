package com.github.woodsmarshes.chat.feature.chat.ui.bubble

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.model.FileType
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.LocalBubbleColors
import com.github.woodsmarshes.chat.core.ui.theme.LocalBubbleShapes
import com.github.woodsmarshes.chat.core.ui.utils.formatFileSize
import com.github.woodsmarshes.chat.core.ui.utils.formatMessageTime
import com.github.woodsmarshes.chat.feature.chat.model.PendingMediaUpload
import kotlin.uuid.Uuid

@Composable
fun PendingMediaBubble(
    upload: PendingMediaUpload,
    progress: Float?,
    onRetry: (Uuid) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bubbleColors = LocalBubbleColors.current
    val bubbleShapes = LocalBubbleShapes.current
    val strings = LocalStrings.current
    val contentColor = bubbleColors.ownContent
    val secondaryColor = contentColor.copy(alpha = 0.75f)

    val typeIcon: ImageVector =
        when (upload.fileType) {
            FileType.IMAGE -> Icons.Default.Image
            FileType.VIDEO -> Icons.Default.Videocam
            FileType.AUDIO -> Icons.Default.Mic
            else -> Icons.AutoMirrored.Filled.InsertDriveFile
        }
    val typeLabel =
        when (upload.fileType) {
            FileType.IMAGE -> strings.mediaImage
            FileType.VIDEO -> strings.mediaVideo
            FileType.AUDIO -> strings.mediaVoice
            else -> strings.mediaFile
        }
    val percent = progress?.let { (it * 100f).toInt().coerceIn(0, 100) }
    val statusText =
        when {
            upload.failed -> strings.messageSendFailed
            percent != null -> "${strings.mediaUploading} $percent%"
            else -> strings.mediaUploading
        }

    Box(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            Column(
                modifier =
                    Modifier
                        .widthIn(min = 180.dp, max = 260.dp)
                        .clip(bubbleShapes.ownBubble)
                        .background(bubbleColors.ownBackground.copy(alpha = 0.85f))
                        .then(
                            if (upload.failed) {
                                Modifier.clickable { onRetry(upload.id) }
                            } else {
                                Modifier
                            },
                        ).padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(contentColor.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = typeLabel,
                            tint = contentColor,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = upload.fileName,
                            color = contentColor,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = formatFileSize(upload.size),
                                color = secondaryColor,
                                fontSize = 11.sp,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = typeLabel,
                                color = secondaryColor,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }

                if (!upload.failed) {
                    Spacer(Modifier.height(6.dp))
                    val indicatorModifier =
                        Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = indicatorModifier,
                            color = contentColor,
                            trackColor = contentColor.copy(alpha = 0.2f),
                            strokeCap = StrokeCap.Round,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = indicatorModifier,
                            color = contentColor,
                            trackColor = contentColor.copy(alpha = 0.2f),
                            strokeCap = StrokeCap.Round,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
            ) {
                if (upload.failed) {
                    Icon(
                        imageVector = Icons.Default.Error,
                        contentDescription = strings.failedCd,
                        tint = bubbleColors.errorColor,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    text = statusText,
                    color = if (upload.failed) bubbleColors.errorColor else bubbleColors.timestampColor,
                    fontSize = 11.sp,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = formatMessageTime(upload.createdAt, strings),
                    color = bubbleColors.timestampColor,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
