package com.nekolaska.calabiyau.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nekolaska.calabiyau.R

internal enum class SettingsPage(private val titleRes: Int, val parent: SettingsPage? = null) {
    HOME(R.string.settings_home),
    QUICK_ENTRIES(R.string.settings_shortcuts, HOME),
    APPEARANCE(R.string.settings_look, HOME),
    WALLPAPER(R.string.settings_wall, HOME),
    DOWNLOADS(R.string.settings_storage, HOME),
    WIKI(R.string.settings_account, HOME),
    ABOUT(R.string.settings_about, HOME),
    COLORS(R.string.settings_colors, APPEARANCE),
    STORAGE(R.string.settings_space, DOWNLOADS);

    val title: String @Composable get() = stringResource(titleRes)
}

internal class SettingsNavigation private constructor(private val pages: List<SettingsPage>) {
    constructor() : this(listOf(SettingsPage.HOME))

    val current get() = pages.last()
    val previous get() = pages.getOrNull(pages.lastIndex - 1)
    operator fun contains(page: SettingsPage): Boolean = page in pages

    // AnimatedContent keeps the outgoing page alive: its late callbacks cannot change the stack.
    fun open(from: SettingsPage, to: SettingsPage): SettingsNavigation =
        if (current == from && to.parent == from) SettingsNavigation(pages + to) else this

    fun pop(from: SettingsPage): SettingsNavigation =
        if (current == from && pages.size > 1) SettingsNavigation(pages.dropLast(1)) else this

    fun save(): List<String> = pages.map { it.name }

    companion object {
        fun restore(names: List<String>): SettingsNavigation {
            var path = SettingsNavigation()
            if (names.firstOrNull() == path.current.name) {
                for (name in names.drop(1)) {
                    // Older saves placed WALLPAPER under APPEARANCE; restore it directly under HOME.
                    if (path.current == SettingsPage.APPEARANCE && name == SettingsPage.WALLPAPER.name) {
                        path = path.pop(SettingsPage.APPEARANCE)
                    }
                    val child = SettingsPage.entries.find { it.name == name && it.parent == path.current } ?: break
                    path = path.open(path.current, child)
                }
            }
            return path
        }
    }
}
