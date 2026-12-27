package dev.sai.collectionplayer.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private val Ink = Color(0xFF0B0A10)
private val Raised = Color(0xFF1B1A23)
private val Lime = Color(0xFFC6DB5E)
private val OnLime = Color(0xFF16180A)
private val Muted = Color(0xFF9A98A5)

private val Colors = darkColorScheme(
    primary = Lime,
    onPrimary = OnLime,
    secondaryContainer = Raised,
    onSecondaryContainer = Color.White,
    background = Ink,
    onBackground = Color.White,
    surface = Ink,
    onSurface = Color.White,
    surfaceVariant = Raised,
    onSurfaceVariant = Muted,
    surfaceContainerLow = Raised,
    surfaceContainer = Raised,
    surfaceContainerHigh = Raised,
    surfaceContainerHighest = Raised,
    outline = Color(0xFF34323F),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}

/** The round button used throughout; [accent] marks the main action. */
@Composable
fun CircleButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    accent: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = if (accent) colors.primary else Color.White.copy(alpha = 0.08f),
            contentColor = if (accent) colors.onPrimary else colors.onSurface,
        ),
    ) {
        Icon(icon, label, Modifier.size(size * 0.45f))
    }
}
