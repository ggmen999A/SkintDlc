package com.sixeyes.util

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.Path2D
import java.awt.geom.Point2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

class TargetEspAssetGeneratorTest {

    private val targetDir = File("src/main/resources/assets/sixeyes/targetesp")

    @Test
    fun generateAllTargetEspAssets() {
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }

        generateGhost()
        generateShuriken()
        generateSakura()
        generateSakuraPetal()

        assertTrue(File(targetDir, "ghost.png").exists(), "ghost.png must exist")
        assertTrue(File(targetDir, "shuriken.png").exists(), "shuriken.png must exist")
        assertTrue(File(targetDir, "sakura.png").exists(), "sakura.png must exist")
        assertTrue(File(targetDir, "sakura_petal.png").exists(), "sakura_petal.png must exist")
    }

    private fun generateGhost() {
        val size = 256
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        applyHints(g)

        val cx = 128.0
        val cy = 94.0
        val r = 62.0

        // Ghost body silhouette with smooth anime wisp curves
        val path = Path2D.Double()
        path.moveTo(66.0, 172.0)
        // Left flank
        path.curveTo(62.0, 130.0, 64.0, cy, cx - r, cy)
        // Top dome
        path.curveTo(cx - r, cy - 36.0, cx - 36.0, cy - r, cx, cy - r)
        path.curveTo(cx + 36.0, cy - r, cx + r, cy - 36.0, cx + r, cy)
        // Right flank
        path.curveTo(cx + r, cy, 194.0, 130.0, 190.0, 172.0)

        // 4 wavy scalloped tails at bottom (classic YouGame / Expensive style)
        path.curveTo(185.0, 206.0, 168.0, 208.0, 160.0, 182.0)
        path.curveTo(152.0, 214.0, 136.0, 216.0, 128.0, 186.0)
        path.curveTo(120.0, 216.0, 104.0, 214.0, 96.0, 182.0)
        path.curveTo(88.0, 208.0, 71.0, 206.0, 66.0, 172.0)
        path.closePath()

        // Ethereal outer glow aura
        g.color = Color(220, 235, 255, 30)
        g.stroke = BasicStroke(20f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(path)
        g.color = Color(240, 245, 255, 65)
        g.stroke = BasicStroke(10f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(path)
        g.color = Color(255, 255, 255, 120)
        g.stroke = BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(path)

        // Luminous gradient body fill
        val gradCenter = Point2D.Double(cx, cy - 10.0)
        val bodyGrad = RadialGradientPaint(
            gradCenter,
            110f,
            floatArrayOf(0.0f, 0.65f, 1.0f),
            arrayOf(
                Color(255, 255, 255, 250),
                Color(248, 250, 255, 235),
                Color(230, 240, 255, 210)
            )
        )
        g.paint = bodyGrad
        g.fill(path)

        // Large expressive eyes
        val eyeW = 14.0
        val eyeH = 26.0
        val eyeY = 88.0
        val leftEyeX = 104.0
        val rightEyeX = 138.0

        g.color = Color(20, 16, 28, 245)
        g.fill(Ellipse2D.Double(leftEyeX, eyeY, eyeW, eyeH))
        g.fill(Ellipse2D.Double(rightEyeX, eyeY, eyeW, eyeH))

        // Big sparkling specular reflections
        g.color = Color(255, 255, 255, 255)
        g.fill(Ellipse2D.Double(leftEyeX + 3.0, eyeY + 4.0, 6.0, 8.0))
        g.fill(Ellipse2D.Double(rightEyeX + 3.0, eyeY + 4.0, 6.0, 8.0))
        g.fill(Ellipse2D.Double(leftEyeX + 7.5, eyeY + 16.0, 3.5, 3.5))
        g.fill(Ellipse2D.Double(rightEyeX + 7.5, eyeY + 16.0, 3.5, 3.5))

        // Cute blushing cheeks
        g.color = Color(255, 165, 195, 140)
        g.fill(Ellipse2D.Double(88.0, 110.0, 18.0, 9.0))
        g.fill(Ellipse2D.Double(150.0, 110.0, 18.0, 9.0))

        // Smile
        val smile = Path2D.Double()
        smile.moveTo(122.0, 114.0)
        smile.curveTo(125.0, 120.0, 131.0, 120.0, 134.0, 114.0)
        g.color = Color(30, 22, 40, 190)
        g.stroke = BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(smile)

        g.dispose()
        ImageIO.write(img, "PNG", File(targetDir, "ghost.png"))
    }

    private fun generateShuriken() {
        val size = 256
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        applyHints(g)

        val cx = 128.0
        val cy = 128.0
        val rTip = 114.0
        val rBase = 38.0
        val rInner = 20.0
        val rRing = 32.0

        val starArea = Area()
        for (i in 0..3) {
            val angle = i * PI * 0.5
            val blade = Path2D.Double()
            blade.moveTo(cx, cy)

            val tipX = cx + cos(angle) * rTip
            val tipY = cy + sin(angle) * rTip

            val ctrlAngle = angle + 0.32
            val ctrlDist = rTip * 0.72
            val ctrlX = cx + cos(ctrlAngle) * ctrlDist
            val ctrlY = cy + sin(ctrlAngle) * ctrlDist

            val baseAngle = angle + PI * 0.5
            val baseX = cx + cos(baseAngle) * rBase
            val baseY = cy + sin(baseAngle) * rBase

            blade.lineTo(tipX, tipY)
            blade.curveTo(ctrlX, ctrlY, baseX + cos(angle) * 12.0, baseY + sin(angle) * 12.0, baseX, baseY)
            blade.closePath()
            starArea.add(Area(blade))
        }

        // Bloom outline
        g.color = Color(255, 255, 255, 45)
        g.stroke = BasicStroke(12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(starArea)
        g.color = Color(255, 255, 255, 95)
        g.stroke = BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(starArea)

        // Main blade fill
        g.color = Color(255, 255, 255, 245)
        g.fill(starArea)

        // Chiseled blade ridge highlights
        for (i in 0..3) {
            val angle = i * PI * 0.5
            val tipX = cx + cos(angle) * rTip
            val tipY = cy + sin(angle) * rTip

            g.color = Color(210, 225, 255, 190)
            g.stroke = BasicStroke(2.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.drawLine(cx.toInt(), cy.toInt(), tipX.toInt(), tipY.toInt())

            val shade = Path2D.Double()
            shade.moveTo(cx, cy)
            shade.lineTo(tipX, tipY)
            val baseAngle = angle + PI * 0.5
            val baseX = cx + cos(baseAngle) * rBase
            val baseY = cy + sin(baseAngle) * rBase
            shade.lineTo(baseX, baseY)
            shade.closePath()
            g.color = Color(160, 180, 215, 60)
            g.fill(shade)
        }

        // Center ring
        g.color = Color(255, 255, 255, 245)
        g.fill(Ellipse2D.Double(cx - rRing, cy - rRing, rRing * 2, rRing * 2))
        g.color = Color(180, 200, 230, 220)
        g.stroke = BasicStroke(2.5f)
        g.draw(Ellipse2D.Double(cx - rRing, cy - rRing, rRing * 2, rRing * 2))

        // Center cutout hole
        g.composite = java.awt.AlphaComposite.Clear
        g.fill(Ellipse2D.Double(cx - rInner, cy - rInner, rInner * 2, rInner * 2))
        g.composite = java.awt.AlphaComposite.SrcOver

        g.color = Color(255, 255, 255, 245)
        g.stroke = BasicStroke(2.0f)
        g.draw(Ellipse2D.Double(cx - rInner, cy - rInner, rInner * 2, rInner * 2))

        g.dispose()
        ImageIO.write(img, "PNG", File(targetDir, "shuriken.png"))
    }

    private fun generateSakura() {
        val size = 256
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        applyHints(g)

        val cx = 128.0
        val cy = 128.0
        val petals = 5

        // Create individual petal paths in their rotated positions
        val petalPaths = ArrayList<Path2D.Double>()
        val fullFlowerArea = Area()

        for (i in 0 until petals) {
            val angle = i * (2.0 * PI / petals) - PI * 0.5
            val cosA = cos(angle)
            val sinA = sin(angle)

            // Petal local coordinates:
            // (0,0) is flower center, pointing along +Y in local coords, which maps to (cx + x*cos - y*sin, cy + x*sin + y*cos)
            // Local petal outline:
            // Base at (0, 8)
            // Left flank: curve to (-42, 65)
            // Left lobe peak: (-18, 104)
            // Center notch: (0, 94)
            // Right lobe peak: (18, 104)
            // Right flank: (42, 65)
            // Back to base: (0, 8)
            fun xform(lx: Double, ly: Double): Point2D.Double {
                // In local coords, ly is distance from center along angle vector,
                // lx is perpendicular (tangential)
                val wx = cx + (cosA * ly - sinA * lx)
                val wy = cy + (sinA * ly + cosA * lx)
                return Point2D.Double(wx, wy)
            }

            val path = Path2D.Double()
            val p0 = xform(0.0, 10.0)
            path.moveTo(p0.x, p0.y)

            val pL1 = xform(-16.0, 24.0)
            val pL2 = xform(-38.0, 48.0)
            val pL3 = xform(-44.0, 68.0)
            path.curveTo(pL1.x, pL1.y, pL2.x, pL2.y, pL3.x, pL3.y)

            val pL4 = xform(-46.0, 84.0)
            val pL5 = xform(-36.0, 98.0)
            val pLobeL = xform(-18.0, 104.0) // Left lobe peak
            path.curveTo(pL4.x, pL4.y, pL5.x, pL5.y, pLobeL.x, pLobeL.y)

            val pNotchL = xform(-8.0, 103.0)
            val pNotchMid = xform(-3.0, 96.0)
            val pNotch = xform(0.0, 94.0) // Gentle heart notch
            path.curveTo(pNotchL.x, pNotchL.y, pNotchMid.x, pNotchMid.y, pNotch.x, pNotch.y)

            val pNotchMidR = xform(3.0, 96.0)
            val pNotchR = xform(8.0, 103.0)
            val pLobeR = xform(18.0, 104.0) // Right lobe peak
            path.curveTo(pNotchMidR.x, pNotchMidR.y, pNotchR.x, pNotchR.y, pLobeR.x, pLobeR.y)

            val pR5 = xform(36.0, 98.0)
            val pR4 = xform(46.0, 84.0)
            val pR3 = xform(44.0, 68.0)
            path.curveTo(pR5.x, pR5.y, pR4.x, pR4.y, pR3.x, pR3.y)

            val pR2 = xform(38.0, 48.0)
            val pR1 = xform(16.0, 24.0)
            path.curveTo(pR2.x, pR2.y, pR1.x, pR1.y, p0.x, p0.y)
            path.closePath()

            petalPaths.add(path)
            fullFlowerArea.add(Area(path))
        }

        // 1. Soft atmospheric bloom aura behind the entire flower
        g.color = Color(255, 175, 205, 30)
        g.stroke = BasicStroke(22f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(fullFlowerArea)
        g.color = Color(255, 195, 220, 55)
        g.stroke = BasicStroke(12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(fullFlowerArea)
        g.color = Color(255, 225, 240, 90)
        g.stroke = BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(fullFlowerArea)

        // 2. Render each petal with individual radial gradient & soft petal edge layering
        for (i in 0 until petals) {
            val angle = i * (2.0 * PI / petals) - PI * 0.5
            val path = petalPaths[i]

            // Petal gradient from warm rose core to delicate pastel pink to luminous pale white-pink tip
            val petalGrad = RadialGradientPaint(
                Point2D.Double(cx, cy),
                112f,
                floatArrayOf(0.0f, 0.28f, 0.68f, 1.0f),
                arrayOf(
                    Color(245, 95, 140, 255),  // Sweet warm rose base
                    Color(255, 160, 195, 250), // Fresh sakura blossom pink
                    Color(255, 215, 230, 248), // Delicate pastel blush
                    Color(255, 248, 252, 255)  // Luminous white-pink petal edge
                )
            )
            g.paint = petalGrad
            g.fill(path)

            // Petal translucent rim highlight
            g.color = Color(255, 255, 255, 80)
            g.stroke = BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.draw(path)

            // Very subtle delicate petal fold shadow
            val tipX = cx + cos(angle) * 75.0
            val tipY = cy + sin(angle) * 75.0
            g.color = Color(235, 110, 155, 55)
            g.stroke = BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.drawLine(cx.toInt(), cy.toInt(), tipX.toInt(), tipY.toInt())
        }

        // 3. Flower Core: Warm glowing blush pistil center
        val coreGrad = RadialGradientPaint(
            Point2D.Double(cx, cy),
            24f,
            floatArrayOf(0.0f, 0.55f, 1.0f),
            arrayOf(
                Color(225, 60, 110, 255),
                Color(245, 95, 145, 230),
                Color(255, 160, 195, 0)
            )
        )
        g.paint = coreGrad
        g.fill(Ellipse2D.Double(cx - 24.0, cy - 24.0, 48.0, 48.0))

        // 4. Authentic Delicate Stamens with Golden Pollen Anthers
        for (i in 0 until petals * 3) {
            val stAngle = i * (2.0 * PI / (petals * 3))
            val stLen = 22.0 + (i % 3) * 6.0
            val stX = cx + cos(stAngle) * stLen
            val stY = cy + sin(stAngle) * stLen

            // Filament
            g.color = Color(230, 85, 130, 180)
            g.stroke = BasicStroke(1.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            g.drawLine(cx.toInt(), cy.toInt(), stX.toInt(), stY.toInt())

            // Golden pollen anther dot with soft glow
            g.color = Color(255, 235, 170, 240) // Warm golden pollen
            g.fill(Ellipse2D.Double(stX - 2.0, stY - 2.0, 4.0, 4.0))
            g.color = Color(255, 255, 240, 255)
            g.fill(Ellipse2D.Double(stX - 1.0, stY - 1.0, 2.0, 2.0))
        }

        // Central bud button
        g.color = Color(210, 50, 95, 240)
        g.fill(Ellipse2D.Double(cx - 7.0, cy - 7.0, 14.0, 14.0))
        g.color = Color(255, 250, 235, 250)
        g.fill(Ellipse2D.Double(cx - 3.5, cy - 3.5, 7.0, 7.0))

        g.dispose()
        ImageIO.write(img, "PNG", File(targetDir, "sakura.png"))
    }

    private fun generateSakuraPetal() {
        val size = 128
        val img = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        applyHints(g)

        val cx = 64.0
        val cy = 64.0

        // Single organic, gently cupped, fluttering cherry blossom petal
        val petal = Path2D.Double()
        // Base stem
        petal.moveTo(cx, 114.0)

        // Left curving contour
        petal.curveTo(38.0, 98.0, 22.0, 70.0, 26.0, 44.0)
        petal.curveTo(28.0, 28.0, 36.0, 18.0, 48.0, 16.0) // Left lobe peak

        // Soft heart cleft at top
        petal.curveTo(54.0, 16.0, 58.0, 21.0, cx, 23.0) // Notch
        petal.curveTo(68.0, 21.0, 74.0, 16.0, 80.0, 16.0) // Right lobe peak

        // Right curving contour
        petal.curveTo(92.0, 18.0, 100.0, 28.0, 102.0, 44.0)
        petal.curveTo(106.0, 70.0, 90.0, 98.0, cx, 114.0)
        petal.closePath()

        // 1. Outer soft pink bloom aura
        g.color = Color(255, 175, 205, 35)
        g.stroke = BasicStroke(14f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(petal)
        g.color = Color(255, 195, 220, 65)
        g.stroke = BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(petal)

        // 2. Smooth petal gradient fill: rose stem base -> pastel pink -> luminous white-pink tip
        val petalGrad = RadialGradientPaint(
            Point2D.Double(cx, 110.0),
            105f,
            floatArrayOf(0.0f, 0.32f, 0.72f, 1.0f),
            arrayOf(
                Color(245, 95, 140, 255),  // Rose base
                Color(255, 165, 195, 250), // Blossom pink body
                Color(255, 215, 230, 245), // Soft pastel blush
                Color(255, 250, 253, 255)  // White-pink edge
            )
        )
        g.paint = petalGrad
        g.fill(petal)

        // 3. Delicate translucent edge highlight for 3D depth
        g.color = Color(255, 255, 255, 90)
        g.stroke = BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(petal)

        // 4. Subtle curved inner vein reflection
        val vein = Path2D.Double()
        vein.moveTo(cx, 108.0)
        vein.curveTo(58.0, 75.0, 59.0, 45.0, cx, 26.0)
        g.color = Color(235, 110, 155, 60)
        g.stroke = BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        g.draw(vein)

        g.dispose()
        ImageIO.write(img, "PNG", File(targetDir, "sakura_petal.png"))
    }

    private fun applyHints(g: Graphics2D) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING, RenderingHints.VALUE_COLOR_RENDER_QUALITY)
    }
}
