package com.tgvault.app.feature.preview

import com.tgvault.app.domain.model.Node
import javax.inject.Inject
import javax.inject.Singleton

data class MediaGalleryPosition(
    val index: Int,
    val total: Int,
)

/** In-memory ordered list of ready image/video items from the current Files view. */
@Singleton
class MediaGalleryQueue
    @Inject
    constructor() {
        @Volatile
        private var items: List<Node> = emptyList()

        fun replace(nodes: List<Node>) {
            items = nodes.distinctBy(Node::id)
        }

        fun adjacent(
            nodeId: String,
            direction: Int,
        ): Node? {
            if (direction != -1 && direction != 1) return null
            val currentIndex = items.indexOfFirst { it.id == nodeId }
            if (currentIndex < 0) return null
            return items.getOrNull(currentIndex + direction)
        }

        fun position(nodeId: String): MediaGalleryPosition? {
            val currentIndex = items.indexOfFirst { it.id == nodeId }
            if (currentIndex < 0) return null
            return MediaGalleryPosition(index = currentIndex + 1, total = items.size)
        }
    }
