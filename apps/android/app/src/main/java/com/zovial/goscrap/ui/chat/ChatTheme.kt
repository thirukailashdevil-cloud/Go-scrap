package com.zovial.goscrap.ui.chat

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.chatPrefsDataStore: DataStore<Preferences> by preferencesDataStore(name = "goscrap_chat_prefs")

enum class ChatThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromRaw(raw: String?): ChatThemeMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
    }
}

enum class ChatWallpaper(val label: String) {
    DEFAULT("Classic"),
    MINT("Soft Mint"),
    SAND("Warm Sand"),
    BOTANICAL("Botanical"),
    DARK_SLATE("Midnight");

    companion object {
        fun fromRaw(raw: String?): ChatWallpaper =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DEFAULT
    }
}

data class ChatPreferences(
    val themeMode: ChatThemeMode = ChatThemeMode.SYSTEM,
    val wallpaper: ChatWallpaper = ChatWallpaper.DEFAULT,
    val enterToSend: Boolean = false,
)

class ChatPreferencesStore(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("chat_theme_mode")
        val WALLPAPER = stringPreferencesKey("chat_wallpaper")
        val ENTER_TO_SEND = booleanPreferencesKey("chat_enter_to_send")
    }

    val prefsFlow: Flow<ChatPreferences> = context.chatPrefsDataStore.data.map { prefs ->
        ChatPreferences(
            themeMode = ChatThemeMode.fromRaw(prefs[Keys.THEME_MODE]),
            wallpaper = ChatWallpaper.fromRaw(prefs[Keys.WALLPAPER]),
            enterToSend = prefs[Keys.ENTER_TO_SEND] ?: false,
        )
    }

    suspend fun setThemeMode(mode: ChatThemeMode) {
        context.chatPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setWallpaper(wallpaper: ChatWallpaper) {
        context.chatPrefsDataStore.edit { it[Keys.WALLPAPER] = wallpaper.name }
    }

    suspend fun setEnterToSend(enabled: Boolean) {
        context.chatPrefsDataStore.edit { it[Keys.ENTER_TO_SEND] = enabled }
    }

    fun observeConversationWallpaperUri(conversationId: String): Flow<String?> {
        val key = stringPreferencesKey("conv_wallpaper_uri_$conversationId")
        return context.chatPrefsDataStore.data.map { prefs -> prefs[key]?.takeIf { it.isNotBlank() } }
    }

    suspend fun setConversationWallpaperUri(conversationId: String, uri: String?) {
        val key = stringPreferencesKey("conv_wallpaper_uri_$conversationId")
        context.chatPrefsDataStore.edit { prefs ->
            if (uri.isNullOrBlank()) prefs.remove(key) else prefs[key] = uri
        }
    }
}

@Immutable
data class ChatPalette(
    val isDark: Boolean,
    val accent: Color,
    val background: Color,
    val headerBg: Color,
    val headerText: Color,
    val outgoingBubble: Color,
    val outgoingText: Color,
    val outgoingMeta: Color,
    val outgoingTickRead: Color,
    val outgoingQuoteBg: Color,
    val outgoingQuoteText: Color,
    val incomingBubble: Color,
    val incomingText: Color,
    val incomingMeta: Color,
    val incomingQuoteBg: Color,
    val incomingQuoteText: Color,
    val composerBg: Color,
    val divider: Color,
)

private fun wallpaperColor(wallpaper: ChatWallpaper, isDark: Boolean): Color = when (wallpaper) {
    ChatWallpaper.DEFAULT -> if (isDark) Color(0xFF0B141A) else Color(0xFFECE5DD)
    ChatWallpaper.MINT -> if (isDark) Color(0xFF0C1C17) else Color(0xFFE4F4EC)
    ChatWallpaper.SAND -> if (isDark) Color(0xFF1A1712) else Color(0xFFF3ECE1)
    ChatWallpaper.BOTANICAL -> if (isDark) Color(0xFF0E1B13) else Color(0xFFDDEEE0)
    ChatWallpaper.DARK_SLATE -> if (isDark) Color(0xFF101820) else Color(0xFFE6ECF2)
}

fun resolveChatPalette(isDark: Boolean, wallpaper: ChatWallpaper): ChatPalette = if (isDark) {
    ChatPalette(
        isDark = true,
        accent = Color(0xFF00A884),
        background = wallpaperColor(wallpaper, true),
        headerBg = Color(0xFF202C33),
        headerText = Color(0xFFE9EDEF),
        outgoingBubble = Color(0xFF005C4B),
        outgoingText = Color(0xFFE9EDEF),
        outgoingMeta = Color(0xFFAEBAC1),
        outgoingTickRead = Color(0xFF53BDEB),
        outgoingQuoteBg = Color(0x33000000),
        outgoingQuoteText = Color(0xFFB7F0CC),
        incomingBubble = Color(0xFF202C33),
        incomingText = Color(0xFFE9EDEF),
        incomingMeta = Color(0xFF8696A0),
        incomingQuoteBg = Color(0x33000000),
        incomingQuoteText = Color(0xFF00A884),
        composerBg = Color(0xFF1F2C34),
        divider = Color(0xFF2A3942),
    )
} else {
    ChatPalette(
        isDark = false,
        accent = Color(0xFF008069),
        background = wallpaperColor(wallpaper, false),
        headerBg = Color(0xFFFFFFFF),
        headerText = Color(0xFF111B21),
        outgoingBubble = Color(0xFFD9FDD3),
        outgoingText = Color(0xFF111B21),
        outgoingMeta = Color(0xFF54656F),
        outgoingTickRead = Color(0xFF0284C7),
        outgoingQuoteBg = Color(0x140E5A2B),
        outgoingQuoteText = Color(0xFF0E5A2B),
        incomingBubble = Color(0xFFFFFFFF),
        incomingText = Color(0xFF111B21),
        incomingMeta = Color(0xFF667781),
        incomingQuoteBg = Color(0xFFF0F2F5),
        incomingQuoteText = Color(0xFF008069),
        composerBg = Color(0xFFFFFFFF),
        divider = Color(0xFFE9EDEF),
    )
}

val LocalChatPalette = staticCompositionLocalOf {
    resolveChatPalette(isDark = false, wallpaper = ChatWallpaper.DEFAULT)
}

/**
 * Isolated Material 3 + WhatsApp-inspired palette scoped STRICTLY to the Chat module.
 * Never alters the global GoScrap application theme or other portals.
 */
@Composable
fun ChatTheme(
    prefs: ChatPreferences,
    content: @Composable () -> Unit,
) {
    val isDark = when (prefs.themeMode) {
        ChatThemeMode.SYSTEM -> isSystemInDarkTheme()
        ChatThemeMode.LIGHT -> false
        ChatThemeMode.DARK -> true
    }
    val palette = resolveChatPalette(isDark, prefs.wallpaper)
    val scheme = if (isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.outgoingBubble,
            onPrimaryContainer = palette.outgoingText,
            background = palette.background,
            onBackground = palette.headerText,
            surface = palette.headerBg,
            onSurface = palette.headerText,
            surfaceVariant = palette.composerBg,
            onSurfaceVariant = palette.incomingMeta,
            outline = palette.divider,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.outgoingBubble,
            onPrimaryContainer = palette.outgoingText,
            background = palette.background,
            onBackground = palette.headerText,
            surface = palette.headerBg,
            onSurface = palette.headerText,
            surfaceVariant = Color(0xFFF0F2F5),
            onSurfaceVariant = palette.incomingMeta,
            outline = palette.divider,
        )
    }

    CompositionLocalProvider(LocalChatPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            content = content,
        )
    }
}
