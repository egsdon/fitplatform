package io.fitplatform.backend

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** A square JPEG of [side] pixels. */
fun testJpeg(side: Int = 32): ByteArray =
    ByteArrayOutputStream().also { ImageIO.write(BufferedImage(side, side, BufferedImage.TYPE_INT_RGB), "jpg", it) }.toByteArray()
