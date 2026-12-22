package app.m3uvod

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Accent = Color(0xFF6EA8FF)

@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Accent, onPrimary = Color(0xFF00255C),
        background = Color(0xFF0B0D12), surface = Color(0xFF151922),
        surfaceVariant = Color(0xFF1E2430), onSurface = Color(0xFFE6E9EF),
        onSurfaceVariant = Color(0xFF9AA3B2), secondaryContainer = Color(0xFF263552),
        onSecondaryContainer = Color(0xFFDCE6FF),
    ),
    shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp)),
    content = content,
)
