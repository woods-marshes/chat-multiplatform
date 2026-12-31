package com.github.woodsmarshes.chat.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.woodsmarshes.chat.core.ui.theme.LocalBubbleColors
import com.github.woodsmarshes.chat.core.ui.theme.isMiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator as MiuixInfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text as MiuixText

enum class ButtonStyle { PRIMARY, SECONDARY, TEXT, TEXT_DANGER, DANGER }

enum class ButtonSize(
    val height: Dp,
    val fontSize: Int,
    val padding: PaddingValues,
) {
    SM(40.dp, 13, PaddingValues(horizontal = 16.dp, vertical = 6.dp)),
    MD(48.dp, 15, PaddingValues(horizontal = 20.dp, vertical = 10.dp)),
    LG(52.dp, 17, PaddingValues(horizontal = 24.dp, vertical = 14.dp)),
}

@Composable
fun ChatAppButton(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.PRIMARY,
    size: ButtonSize = ButtonSize.MD,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    fullWidth: Boolean = false,
) {
    val effectiveModifier =
        (if (fullWidth) modifier.fillMaxWidth() else modifier)
            .minimumInteractiveComponentSize()
            .heightIn(min = size.height)

    if (isMiuixTheme()) {
        val colorScheme = MiuixTheme.colorScheme
        val textColor =
            when (style) {
                ButtonStyle.PRIMARY -> colorScheme.onPrimary
                ButtonStyle.SECONDARY -> colorScheme.onSecondaryVariant
                ButtonStyle.TEXT -> colorScheme.primary
                ButtonStyle.TEXT_DANGER -> colorScheme.error
                ButtonStyle.DANGER -> colorScheme.onError
            }
        val miuixColors =
            when (style) {
                ButtonStyle.PRIMARY -> {
                    val base = MiuixButtonDefaults.buttonColorsPrimary()
                    if (isLoading) {
                        base.copy(
                            disabledColor = colorScheme.primary,
                            disabledContentColor = colorScheme.onPrimary,
                        )
                    } else {
                        base
                    }
                }

                ButtonStyle.SECONDARY -> {
                    val base = MiuixButtonDefaults.buttonColors()
                    if (isLoading) {
                        base.copy(
                            disabledColor = colorScheme.secondaryVariant,
                            disabledContentColor = colorScheme.onSecondaryVariant,
                        )
                    } else {
                        base
                    }
                }

                ButtonStyle.TEXT, ButtonStyle.TEXT_DANGER -> {
                    val base = MiuixButtonDefaults.buttonColors(color = Color.Transparent)
                    if (isLoading) {
                        base.copy(
                            disabledColor = Color.Transparent,
                            disabledContentColor = textColor,
                        )
                    } else {
                        base
                    }
                }

                ButtonStyle.DANGER -> {
                    val base = MiuixButtonDefaults.buttonColors(color = colorScheme.error)
                    if (isLoading) {
                        base.copy(
                            disabledColor = colorScheme.error,
                            disabledContentColor = colorScheme.onError,
                        )
                    } else {
                        base
                    }
                }
            }
        MiuixButton(
            onClick = onClick,
            modifier = effectiveModifier,
            enabled = enabled && !isLoading,
            minHeight = size.height,
            insideMargin = size.padding,
            colors = miuixColors,
        ) {
            Box(contentAlignment = Alignment.Center) {
                val labelColor = if (isLoading) textColor else top.yukonga.miuix.kmp.theme.LocalContentColor.current
                MiuixText(
                    text = label,
                    color = labelColor,
                    fontSize = size.fontSize.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.alpha(if (isLoading) 0f else 1f),
                )
                if (isLoading) {
                    MiuixInfiniteProgressIndicator(
                        size = 18.dp,
                        strokeWidth = 2.dp,
                        color = textColor,
                    )
                }
            }
        }
        return
    }

    val bubbleColors = LocalBubbleColors.current
    val colorScheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val baseColors =
        when (style) {
            ButtonStyle.PRIMARY -> {
                ButtonDefaults.buttonColors(
                    containerColor = bubbleColors.ownBackground,
                    contentColor = bubbleColors.ownContent,
                    disabledContainerColor = bubbleColors.ownBackground.copy(alpha = 0.4f),
                )
            }

            ButtonStyle.SECONDARY -> {
                ButtonDefaults.outlinedButtonColors(contentColor = bubbleColors.ownBackground)
            }

            ButtonStyle.TEXT -> {
                ButtonDefaults.textButtonColors()
            }

            ButtonStyle.TEXT_DANGER -> {
                ButtonDefaults.textButtonColors(contentColor = colorScheme.error)
            }

            ButtonStyle.DANGER -> {
                ButtonDefaults.buttonColors(
                    containerColor = colorScheme.error,
                    contentColor = colorScheme.onError,
                )
            }
        }
    // While loading the button is disabled to block clicks but keeps its enabled palette
    // so the spinner stays high-contrast and the layout does not flicker.
    val colors =
        if (isLoading) {
            baseColors.copy(
                disabledContainerColor = baseColors.containerColor,
                disabledContentColor = baseColors.contentColor,
            )
        } else {
            baseColors
        }

    val buttonContent: @Composable () -> Unit = {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = size.fontSize.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.alpha(if (isLoading) 0f else 1f),
            )
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = LocalContentColor.current,
                    strokeWidth = 2.dp,
                )
            }
        }
    }

    when (style) {
        ButtonStyle.PRIMARY -> {
            Button(
                onClick = onClick,
                modifier = effectiveModifier,
                enabled = enabled && !isLoading,
                shape = shape,
                colors = colors,
                contentPadding = size.padding,
            ) {
                buttonContent()
            }
        }

        ButtonStyle.SECONDARY -> {
            OutlinedButton(
                onClick = onClick,
                modifier = effectiveModifier,
                enabled = enabled && !isLoading,
                shape = shape,
                colors = colors,
                contentPadding = size.padding,
            ) {
                buttonContent()
            }
        }

        ButtonStyle.TEXT -> {
            TextButton(
                onClick = onClick,
                modifier = effectiveModifier,
                enabled = enabled && !isLoading,
                colors = colors,
                contentPadding = size.padding,
            ) {
                buttonContent()
            }
        }

        ButtonStyle.TEXT_DANGER -> {
            TextButton(
                onClick = onClick,
                modifier = effectiveModifier,
                enabled = enabled && !isLoading,
                colors = colors,
                contentPadding = size.padding,
            ) {
                buttonContent()
            }
        }

        ButtonStyle.DANGER -> {
            Button(
                onClick = onClick,
                modifier = effectiveModifier,
                enabled = enabled && !isLoading,
                shape = shape,
                colors = colors,
                contentPadding = size.padding,
            ) {
                buttonContent()
            }
        }
    }
}
