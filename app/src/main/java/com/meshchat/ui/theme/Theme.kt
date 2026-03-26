package com.meshchat.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Dark mesh-style palette
val MeshDarkBackground = Color(0xFF0D1117)
val MeshSurface = Color(0xFF161B22)
val MeshSurfaceVariant = Color(0xFF21262D)
val MeshPrimary = Color(0xFF3B82F6)
val MeshPrimaryVariant = Color(0xFF2563EB)
val MeshSecondary = Color(0xFF10B981)
val MeshOnBackground = Color(0xFFE6EDF3)
val MeshOnSurface = Color(0xFFCDD9E5)
val MeshBubbleOwn = Color(0xFF1D4ED8)
val MeshBubblePeer = Color(0xFF1E293B)
val MeshEncryptedBadge = Color(0xFF059669)

private val DarkColorScheme = darkColorScheme(
    primary = MeshPrimary,
    secondary = MeshSecondary,
    background = MeshDarkBackground,
    surface = MeshSurface,
    surfaceVariant = MeshSurfaceVariant,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = MeshOnBackground,
    onSurface = MeshOnSurface,
    outline = Color(0xFF30363D)
)

@Composable
fun MeshChatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography(),
        content = content
    )
}
