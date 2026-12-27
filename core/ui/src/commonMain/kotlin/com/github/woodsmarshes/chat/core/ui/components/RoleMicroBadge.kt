package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.model.ConversationRole
import com.github.woodsmarshes.chat.core.ui.resources.LocalStrings
import com.github.woodsmarshes.chat.core.ui.theme.appWarningContainerColor
import com.github.woodsmarshes.chat.core.ui.theme.appWarningContentColor

/**
 * Refined micro-pill badge for group Owner and Admin roles.
 * Ordinary members (`MEMBER` / `PARTICIPANT`) are intentionally not badged.
 */
@Composable
fun RoleMicroBadge(
    role: ConversationRole?,
    modifier: Modifier = Modifier,
) {
    val strings = LocalStrings.current
    val label =
        when (role) {
            ConversationRole.OWNER -> strings.roleOwner
            ConversationRole.ADMIN -> strings.roleAdmin
            else -> return
        }

    val (bgColor, textColor) =
        when (role) {
            ConversationRole.OWNER -> {
                appWarningContainerColor() to appWarningContentColor()
            }

            ConversationRole.ADMIN -> {
                val primary = MaterialTheme.colorScheme.primary
                primary.copy(alpha = 0.14f) to primary
            }
        }

    Text(
        text = label,
        color = textColor,
        style =
            LocalTextStyle.current.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium,
                lineHeightStyle =
                    LineHeightStyle(
                        alignment = LineHeightStyle.Alignment.Center,
                        trim = LineHeightStyle.Trim.Both,
                    ),
            ),
        modifier =
            modifier
                .clip(RoundedCornerShape(4.dp))
                .background(bgColor)
                .padding(horizontal = 5.dp, vertical = 2.dp),
    )
}
