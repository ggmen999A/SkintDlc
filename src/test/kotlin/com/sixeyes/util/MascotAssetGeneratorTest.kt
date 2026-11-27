package com.sixeyes.util

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File
import java.util.ArrayDeque
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertTrue

class MascotAssetGeneratorTest {

    @Test
    fun processMascotAsset() {
        val srcFile1 = File("C:/Users/Rman/.gemini/antigravity/brain/014b1bd8-7983-4315-99b9-5cf15c4300f4/girl_png_1795268247132.jpg")
        val srcFile2 = File("C:/Users/Rman/.gemini/antigravity/brain/014b1bd8-7983-4315-99b9-5cf15c4300f4/girl_1795268210308.jpg")
        val srcFile = if (srcFile1.exists()) srcFile1 else srcFile2
        assertTrue(srcFile.exists(), "Source mascot image must exist")

        val src = ImageIO.read(srcFile)
        val w = src.width
        val h = src.height

        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val visited = Array(w) { BooleanArray(h) }
        val queue = ArrayDeque<Pair<Int, Int>>()

        fun isBg(rgb: Int): Boolean {
            val c = Color(rgb)
            return c.red >= 235 && c.green >= 235 && c.blue >= 235
        }

        // Enqueue boundary pixels
        for (x in 0 until w) {
            if (isBg(src.getRGB(x, 0))) {
                visited[x][0] = true
                queue.add(x to 0)
            }
            if (isBg(src.getRGB(x, h - 1))) {
                visited[x][h - 1] = true
                queue.add(x to h - 1)
            }
        }
        for (y in 0 until h) {
            if (isBg(src.getRGB(0, y))) {
                if (!visited[0][y]) {
                    visited[0][y] = true
                    queue.add(0 to y)
                }
            }
            if (isBg(src.getRGB(w - 1, y))) {
                if (!visited[w - 1][y]) {
                    visited[w - 1][y] = true
                    queue.add(w - 1 to y)
                }
            }
        }

        val dx = intArrayOf(-1, 1, 0, 0)
        val dy = intArrayOf(0, 0, -1, 1)

        while (!queue.isEmpty()) {
            val (cx, cy) = queue.poll()
            for (i in 0 until 4) {
                val nx = cx + dx[i]
                val ny = cy + dy[i]
                if (nx in 0 until w && ny in 0 until h) {
                    if (!visited[nx][ny] && isBg(src.getRGB(nx, ny))) {
                        visited[nx][ny] = true
                        queue.add(nx to ny)
                    }
                }
            }
        }

        for (y in 0 until h) {
            for (x in 0 until w) {
                if (visited[x][y]) {
                    out.setRGB(x, y, 0) // Fully transparent
                } else {
                    val rgb = src.getRGB(x, y)
                    val c = Color(rgb)
                    // Check if adjacent to background for antialiasing
                    var hasBgNeighbor = false
                    for (i in 0 until 4) {
                        val nx = x + dx[i]
                        val ny = y + dy[i]
                        if (nx in 0 until w && ny in 0 until h && visited[nx][ny]) {
                            hasBgNeighbor = true
                            break
                        }
                    }

                    if (hasBgNeighbor && c.red > 215 && c.green > 215 && c.blue > 215) {
                        val brightness = (c.red + c.green + c.blue) / 3f
                        val alpha = max(0, min(255, ((255 - brightness) * 4.5f).toInt()))
                        val edgeColor = Color(c.red, c.green, c.blue, alpha)
                        out.setRGB(x, y, edgeColor.rgb)
                    } else {
                        out.setRGB(x, y, (0xFF shl 24) or (rgb and 0x00FFFFFF))
                    }
                }
            }
        }

        val destDir = File("src/main/resources/assets/sixeyes/textures/mascots")
        destDir.mkdirs()
        val destFile = File(destDir, "girl.png")
        ImageIO.write(out, "png", destFile)
        println("Saved mascot to ${destFile.absolutePath} (size=${destFile.length()} bytes)")
        assertTrue(destFile.exists(), "girl.png must be created")
    }
}
