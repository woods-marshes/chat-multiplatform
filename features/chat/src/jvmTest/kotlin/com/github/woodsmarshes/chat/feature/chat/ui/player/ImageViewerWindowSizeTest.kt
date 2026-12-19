package com.github.woodsmarshes.chat.feature.chat.ui.player

import com.github.woodsmarshes.chat.core.model.ImageContent
import kotlin.test.Test
import kotlin.test.assertEquals

class ImageViewerWindowSizeTest {
    @Test
    fun landscapeFillsDefaultWidth() {
        val size = imageViewerWindowSize(image(width = 1920, height = 1080))
        assertEquals(960f, size.width.value)
        assertEquals(540f, size.height.value)
    }

    @Test
    fun portraitKeepsAspectRatio() {
        val size = imageViewerWindowSize(image(width = 1080, height = 1920))
        assertEquals(427.5f, size.width.value)
        assertEquals(760f, size.height.value)
    }

    @Test
    fun missingDimensionsUseFourByThree() {
        val size = imageViewerWindowSize(image(width = 0, height = 0))
        assertEquals(960f, size.width.value)
        assertEquals(720f, size.height.value)
    }

    @Test
    fun extremeAspectClampsMinimumSize() {
        val size = imageViewerWindowSize(image(width = 100, height = 2000))
        assertEquals(360f, size.width.value)
        assertEquals(760f, size.height.value)
    }

    private fun image(
        width: Int,
        height: Int,
    ) = ImageContent(
        url = "/v1/files/content/image",
        fileName = "image.jpg",
        width = width,
        height = height,
        size = 0L,
    )
}
