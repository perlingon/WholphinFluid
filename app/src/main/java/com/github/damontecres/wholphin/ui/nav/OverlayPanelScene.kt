package com.github.damontecres.wholphin.ui.nav

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

/**
 * Metadata for a [NavEntry] that is shown as a panel over the page it was opened from (the settings
 * pages), like the search side panel, instead of replacing it
 */
internal const val OverlayPanelMetadataKey = "wholphin_overlay_panel"

internal val overlayPanelMetadata: Map<String, Any> = mapOf(OverlayPanelMetadataKey to true)

private val NavEntry<*>.isOverlayPanel: Boolean get() = metadata[OverlayPanelMetadataKey] == true

/**
 * Shows an entry marked with [overlayPanelMetadata] over the page below it. Overlay entries opened
 * from another (a settings screen from the main settings) replace each other: only the last is shown
 */
internal class OverlayPanelSceneStrategy<T : Any> : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val last = entries.lastOrNull() ?: return null
        if (!last.isOverlayPanel) return null
        val underneath = entries.dropLastWhile { it.isOverlayPanel }
        if (underneath.isEmpty()) return null
        return OverlayPanelScene(
            key = last.contentKey,
            entry = last,
            previousEntries = entries.dropLast(1),
            overlaidEntries = underneath,
        )
    }
}

private class OverlayPanelScene<T : Any>(
    override val key: Any,
    private val entry: NavEntry<T>,
    override val previousEntries: List<NavEntry<T>>,
    override val overlaidEntries: List<NavEntry<T>>,
) : OverlayScene<T> {
    override val entries: List<NavEntry<T>> = listOf(entry)

    override val content: @Composable () -> Unit = { entry.Content() }
}
