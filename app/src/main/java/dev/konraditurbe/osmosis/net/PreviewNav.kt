package dev.konraditurbe.osmosis.net

import dev.konraditurbe.osmosis.core.CameraFile
import dev.konraditurbe.osmosis.core.TrimRange

/**
 * Bridges the grid's **filtered** list and its actions into the full-screen preview, so the viewer
 * can swipe between items and toggle queue / favorite / delete live without relaunching per swipe.
 */
object PreviewNav {
    @Volatile var items: List<CameraFile> = emptyList()
    @Volatile var isQueued: ((path: String) -> Boolean)? = null
    @Volatile var trimFor: ((path: String) -> TrimRange?)? = null
    @Volatile var setQueued: ((path: String, queued: Boolean, trim: TrimRange?, member: CameraFile?) -> Unit)? = null
    @Volatile var toggleFavorite: ((file: CameraFile, on: Boolean, onResult: (Boolean) -> Unit) -> Unit)? = null
    @Volatile var deleteFile: ((file: CameraFile, onResult: (Boolean) -> Unit) -> Unit)? = null
    @Volatile var expandBurst: ((file: CameraFile, onResult: (List<CameraFile>) -> Unit) -> Unit)? = null
    @Volatile var onDisconnected: (() -> Unit)? = null

    fun clear() {
        items = emptyList()
        isQueued = null
        trimFor = null
        setQueued = null
        toggleFavorite = null
        deleteFile = null
        expandBurst = null
        onDisconnected = null
    }
}
