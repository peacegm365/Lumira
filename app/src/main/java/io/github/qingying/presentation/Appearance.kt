package io.github.qingying.presentation

import android.content.SharedPreferences

enum class ThemeMode(val title: String) { SYSTEM("跟随系统"), LIGHT("浅色"), DARK("深色") }
enum class AccentSource(val title: String) { DEFAULT("Miuix 默认"), WALLPAPER("壁纸取色"), CUSTOM("自定义颜色") }

data class Appearance(
    val mode: ThemeMode = ThemeMode.SYSTEM,
    val accent: AccentSource = AccentSource.DEFAULT,
    val seed: Long = 0xFFFF6900,
    val palette: String = "TonalSpot",
    val pageScale: Float = 1f,
    val barSpacing: Float = 65f,
    val barBottom: Float = 24f,
    val barScale: Float = 1f,
    val hideBottomBar: Boolean = true,
    val hideSideBar: Boolean = true,
    val hideCaption: Boolean = true,
    val hideTopBar: Boolean = true,
    val hideProgress: Boolean = false,
    val predictiveBack: Boolean = true,
) {
    fun save(preferences: SharedPreferences) {
        preferences.edit().putFloat("bar_scale", barScale)
            .putBoolean("hide_bottom_bar", hideBottomBar).putBoolean("hide_side_bar", hideSideBar)
            .putBoolean("hide_caption", hideCaption).putBoolean("hide_top_bar", hideTopBar).putBoolean("hide_progress", hideProgress).putString("theme_mode", mode.name).putString("theme_accent", accent.name)
            .putLong("theme_seed", seed).putString("theme_palette", palette)
            .putBoolean("predictive_back", predictiveBack).putFloat("page_scale", pageScale).putFloat("bar_spacing", barSpacing).putFloat("bar_bottom", barBottom).apply()
    }
    companion object {
        fun load(preferences: SharedPreferences) = Appearance(
            mode = ThemeMode.entries.firstOrNull { it.name == preferences.getString("theme_mode", null) } ?: ThemeMode.SYSTEM,
            accent = AccentSource.entries.firstOrNull { it.name == preferences.getString("theme_accent", null) } ?: AccentSource.DEFAULT,
            seed = preferences.getLong("theme_seed", 0xFFFF6900),
            palette = preferences.getString("theme_palette", "TonalSpot") ?: "TonalSpot",
            pageScale = preferences.getFloat("page_scale", 1f).coerceIn(.8f, 1.1f),
            barSpacing = preferences.getFloat("bar_spacing", 65f).coerceIn(45f, 75f),
            barBottom = preferences.getFloat("bar_bottom", 24f).coerceIn(8f, 36f),
            barScale = preferences.getFloat("bar_scale", 1f).coerceIn(.8f, 1.2f),
            hideBottomBar = preferences.getBoolean("hide_bottom_bar", true),
            hideSideBar = preferences.getBoolean("hide_side_bar", true),
            hideCaption = preferences.getBoolean("hide_caption", true),
            hideTopBar = preferences.getBoolean("hide_top_bar", true),
            hideProgress = preferences.getBoolean("hide_progress", false),
            predictiveBack = preferences.getBoolean("predictive_back", true),
        )
    }
}
