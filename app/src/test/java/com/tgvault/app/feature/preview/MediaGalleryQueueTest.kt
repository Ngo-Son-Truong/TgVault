package com.tgvault.app.feature.preview

import com.tgvault.app.domain.model.Node
import com.tgvault.app.domain.model.NodeStatus
import com.tgvault.app.domain.model.NodeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaGalleryQueueTest {
    @Test
    fun `returns neighboring media and its position`() {
        val queue = MediaGalleryQueue()
        val nodes = listOf(node("a"), node("b"), node("c"))
        queue.replace(nodes)

        assertEquals("b", queue.adjacent("a", 1)?.id)
        assertEquals("b", queue.adjacent("c", -1)?.id)
        assertNull(queue.adjacent("a", -1))
        assertNull(queue.adjacent("c", 1))
        assertEquals(MediaGalleryPosition(2, 3), queue.position("b"))
    }

    @Test
    fun `removes duplicate ids while preserving order`() {
        val queue = MediaGalleryQueue()
        queue.replace(listOf(node("a"), node("a"), node("b")))

        assertEquals(MediaGalleryPosition(1, 2), queue.position("a"))
        assertEquals("b", queue.adjacent("a", 1)?.id)
    }

    private fun node(id: String) =
        Node(
            id = id,
            parentId = null,
            type = NodeType.FILE,
            name = "$id.jpg",
            nameNormalized = "$id.jpg",
            mimeType = "image/jpeg",
            sizeBytes = 1,
            sha256 = null,
            chunkCount = 1,
            chunkSize = 1,
            encrypted = false,
            status = NodeStatus.READY,
            createdAt = 0L,
            modifiedAt = 0L,
            trashedAt = null,
            trashRootId = null,
        )
}
