package dev.mizzenmast.second.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mizzenmast.second.data.TotpAccount

/**
 * One account. The whole card is the copy target — the old dedicated copy icon
 * was a smaller tap area for the thing people do every single time they open
 * the app. Destructive actions moved into the overflow menu so a stray tap
 * can't delete a seed.
 */
@Composable
fun TotpCard(
    modifier: Modifier = Modifier,
    account: TotpAccount,
    code: String,
    secondsRemaining: Int,
    progress: Float,
    copied: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var menuOpen by remember { mutableStateOf(false) }

    val expiring = secondsRemaining <= 5
    val accent = MaterialTheme.colorScheme.primary
    val warn = MaterialTheme.colorScheme.error

    // A sub-second tween would fight the once-a-second tick and stutter; this
    // one lands just as the next tick arrives.
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = if (progress > 0.95f) 0 else 980),
        label = "progress"
    )

    val borderColor by animateColorAsState(
        targetValue = if (copied) accent else MaterialTheme.colorScheme.outline,
        animationSpec = tween(durationMillis = if (copied) 90 else 500),
        label = "border"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(width = if (copied) 1.5.dp else 1.dp, color = borderColor),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .clickable(onClickLabel = "Copy code") {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCopy()
                }
                .padding(start = 16.dp, top = 14.dp, end = 10.dp, bottom = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Monogram(account.issuer)

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.issuer,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    // Copy used to be silent on Android 12 and below; the line
                    // swaps in place so nothing shifts.
                    Text(
                        text = if (copied) "Copied to clipboard" else account.accountName,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (copied) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "More options for ${account.issuer}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            onClick = { menuOpen = false; onEdit() }
                        )
                        // Hidden rather than greyed when they'd do nothing.
                        if (canMoveUp) {
                            DropdownMenuItem(
                                text = { Text("Move up") },
                                leadingIcon = { Icon(Icons.Outlined.ArrowUpward, contentDescription = null) },
                                onClick = { menuOpen = false; onMoveUp() }
                            )
                        }
                        if (canMoveDown) {
                            DropdownMenuItem(
                                text = { Text("Move down") },
                                leadingIcon = { Icon(Icons.Outlined.ArrowDownward, contentDescription = null) },
                                onClick = { menuOpen = false; onMoveDown() }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Remove", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatCode(code),
                    style = MaterialTheme.typography.displaySmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 34.sp,
                    color = if (expiring) warn else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        // "1 2 3 4 5 6", not "one hundred twenty-three thousand...".
                        .semantics { contentDescription = code.toCharArray().joinToString(" ") }
                )

                Spacer(modifier = Modifier.width(8.dp))

                CountdownDial(
                    progress = animatedProgress,
                    seconds = secondsRemaining,
                    color = if (expiring) warn else accent,
                    track = MaterialTheme.colorScheme.outlineVariant
                )

                Spacer(modifier = Modifier.width(6.dp))
            }
        }
    }
}

/** Ring instead of a bar — it reads as a clock, and it survives long issuer names. */
@Composable
private fun CountdownDial(
    progress: Float,
    seconds: Int,
    color: Color,
    track: Color
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(40.dp)) {
            val stroke = 3.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)

            drawArc(
                color = track,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke)
            )

            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke)
            )
        }

        Text(
            text = seconds.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = color
        )
    }
}

private val monogramPalette = listOf(
    Color(0xFF7BC96F), Color(0xFF5BA8E8), Color(0xFFE8925B),
    Color(0xFFC77BE8), Color(0xFF49C5B6), Color(0xFFE8646A),
    Color(0xFFD6B23F), Color(0xFF8C8FE8)
)

@Composable
private fun Monogram(issuer: String) {
    val tint = monogramPalette[(issuer.lowercase().hashCode() and 0x7fffffff) % monogramPalette.size]

    // The pastel letters were ~2:1 against their own tint on a white card.
    // Pull the letter toward the text colour in light mode so it's readable.
    val light = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val letter = if (light) lerp(tint, MaterialTheme.colorScheme.onSurface, 0.5f) else tint

    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .background(tint.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = issuer.firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = letter
        )
    }
}

private fun formatCode(code: String): String = when (code.length) {
    6 -> "${code.take(3)} ${code.drop(3)}"
    8 -> "${code.take(4)} ${code.drop(4)}"
    else -> code
}
