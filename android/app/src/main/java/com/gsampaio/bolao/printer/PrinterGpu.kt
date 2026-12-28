package com.gsampaio.bolao.printer

import android.content.res.Resources
import android.opengl.GLES30 as GL
import android.opengl.Matrix
import androidx.compose.ui.graphics.toArgb
import com.gsampaio.bolao.R
import com.gsampaio.bolao.ui.PaperArt

/** Two passes over the same meshes: a depth map from the sun, then the viewer's camera. */
internal class PrinterGpu(resources: Resources, art: PaperArt, sequence: CheckSequence) {
    private val ink = art.ink
    private val dark = ink.dark
    private val maxTexture = IntArray(1).also { GL.glGetIntegerv(GL.GL_MAX_TEXTURE_SIZE, it, 0) }[0]
    private val main = Program(resources, R.raw.printer_vert, R.raw.printer_frag)
    private val shadow = Program(resources, R.raw.printer_vert, R.raw.shadow_frag)
    private val backdrop = Program(resources, R.raw.backdrop_vert, R.raw.backdrop_frag)
    private val shadows = Shadows(minOf(2048, maxTexture))
    private val grain = Texture().apply { grain() }
    private val images = Pictures(art, sequence.draw)
    private val roll = PaperRoll(art, sequence, maxTexture)
    private val shell = Mesh(PrinterBody.shell)
    private val gaps = Mesh(PrinterBody.gaps)
    private val cutter = Mesh(PrinterBody.cutter)
    private val cap = Mesh(PrinterBody.keycap)
    private val lamp = Mesh(PrinterBody.lamp)
    private val coins = Mesh(PrinterBody.coin, instanced = true)
    private val display = Mesh { quad(2.92f, .63f, V(0f, 1.2f, PrinterBody.FRONT + .016f)) }
    private val glow = Mesh { quad(2.86f, .014f, V(0f, .235f, PrinterBody.FRONT + .012f)) }
    private val word = Mesh { quad(.8f, .24f, V(-1.09f, 1.72f, PrinterBody.FRONT + .004f)) }
    private val digits = Mesh { quad(1.1f, .13f, V(-.995f, .505f, PrinterBody.FRONT + .004f)) }
    private val button = Mesh { quad(1.52f, .4f, V(z = .031f)) }
    private val slip = Mesh { quad(2.8f, 3.74f) }
    private val floor = Mesh { floor(30f, 30f) }
    private val contact = Mesh { floor(6f, 6.1f, V(0f, .004f, -.25f)) }
    private val strip = floats((PaperMesh.SEGMENTS + 1) * 2 * STRIDE)
    private val paper = Mesh(FloatArray(strip.capacity()), GL.GL_TRIANGLE_STRIP)
    private val instances = floats(150 * 16)
    private val unit = identity()
    private val led = identity()

    init {
        val sun = V(-2.6f, 10f, 5.5f)
        val direction = sun.unit()
        val light = identity()
        val projection = identity()
        Matrix.orthoM(projection, 0, -4f, 4f, -3f, 7f, 1f, 22f)
        light.product(projection, identity().apply { look(sun) })
        shadow.use()
        shadow.set("uView", light)
        main.use()
        main.set("uLight", light)
        main.set("uExposure", if (dark) 1.25f else 1.12f)
        main.set("uSlot", PrinterBody.FRONT + .012f)
        main.set("uImage", 0)
        main.set("uShadow", 1)
        main.set("uGrain", 2)
        GL.glUniform4f(main["uSun"], direction.x, direction.y, direction.z, if (dark) 2f else 2.4f)
        backdrop.use()
        backdrop.rgb("uDesk", ink.desk.toArgb())
        backdrop.rgb("uGlow", if (dark) 0x3b3e43 else 0xffffff)
        GL.glEnable(GL.GL_DEPTH_TEST)
        GL.glDepthFunc(GL.GL_LEQUAL)
        GL.glBlendFunc(GL.GL_ONE, GL.GL_ONE_MINUS_SRC_ALPHA)
        val error = GL.glGetError()
        check(error == GL.GL_NO_ERROR) { "GL setup: 0x${error.toString(16)}" }
    }

    // Values match the material selector in printer_frag.glsl.
    private enum class Kind { LIT, LABEL, PLAIN, FLOOR, CONTACT, PAPER, SLIP, COIN, GLASS }

    private fun submit(
        mesh: Mesh, kind: Kind, model: FloatArray, rgb: Int = 0xffffff,
        alpha: Float = 1f, rough: Float = .5f, metal: Float = 0f, bump: Float = 0f,
        image: Texture? = null, instances: Int = 0,
    ) {
        main.set("uModel", model)
        main.set("uKind", kind.ordinal)
        main.set("uInstanced", if (instances > 0) 1 else 0)
        GL.glUniform4f(main["uColor"], (rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f, alpha)
        GL.glUniform3f(main["uMaterial"], rough, metal, bump)
        image?.bind()
        mesh.draw(instances)
    }

    private fun cast(s: PrinterScene) {
        shadows.begin()
        shadow.use()
        shadow.set("uInstanced", 0)
        shadow.set("uModel", s.body)
        shell.draw()
        gaps.draw()
        if (s.frame.fed > 0) {
            shadow.set("uModel", s.paper)
            paper.draw()
        }
        if (s.slipVisible) {
            shadow.set("uModel", s.slip)
            slip.draw()
        }
        if (s.coins.count > 0) {
            shadow.set("uInstanced", 1)
            coins.draw(s.coins.count)
        }
    }

    fun draw(s: PrinterScene, width: Int, height: Int, dt: Float) {
        if (s.frame.fed > 0) {
            roll.update(s.frame, s.end)
            s.paperVertices(strip)
            paper.upload(strip)
        }
        if (s.coins.count > 0) {
            s.coins.instances(instances, s.sink)
            coins.upload(instances, instances = true)
        }
        images.update(s.frame.display, dt, s.still)
        cast(s)
        shadows.end(width, height)

        GL.glClear(GL.GL_COLOR_BUFFER_BIT or GL.GL_DEPTH_BUFFER_BIT)
        GL.glDepthMask(false)
        GL.glBindVertexArray(0)
        backdrop.use()
        GL.glDrawArrays(GL.GL_TRIANGLES, 0, 3)
        main.use()
        main.set("uView", s.camera)
        main.set("uEye", s.eye)
        shadows.depth.bind(1)
        grain.bind(2)
        images.coin.bind()
        submit(floor, Kind.FLOOR, unit, alpha = if (dark) .35f else .1f)
        if (s.bodyY > -.1f) submit(contact, Kind.CONTACT, s.contact, alpha = (if (dark) .85f else .42f) * s.spread)

        GL.glDepthMask(true)
        submit(shell, Kind.LIT, s.body, if (dark) 0x1d1f21 else 0x1b1c1e, rough = .56f, bump = .35f)
        submit(gaps, Kind.LIT, s.body, 0x08090a, rough = .8f)
        submit(cutter, Kind.LIT, s.body, 0x8d9296, rough = .35f, metal = 1f)
        submit(cap, Kind.LIT, s.key, if (dark) 0x2f3235 else 0x26282b, bump = .3f)
        submit(display, Kind.GLASS, s.body, image = images.display)
        for (i in 0..5) {
            s.body.copyInto(led)
            led.translate(-1.42f + i * .17f, .66f, PrinterBody.FRONT + .002f)
            submit(lamp, Kind.PLAIN, led, if (i < s.frame.lamps) 0x5b9bff else 0x3a3d41)
        }
        if (s.coins.count > 0) submit(coins, Kind.COIN, unit, 0xe9a92e, rough = .3f, metal = .85f,
            image = images.coin, instances = s.coins.count)
        if (s.frame.fed > 0) submit(paper, Kind.PAPER, s.paper, ink.paper.toArgb(), image = roll.texture)
        if (s.slipVisible) submit(slip, Kind.SLIP, s.slip, image = images.slip)

        GL.glDepthMask(false)
        submit(word, Kind.LABEL, s.body, image = images.word)
        submit(digits, Kind.LABEL, s.body, image = images.digits)
        submit(button, Kind.LABEL, s.key, image = if (s.finished) images.save else images.skip)
        if (s.slotGlow > 0) submit(glow, Kind.PLAIN, s.body, 0x6aa4ff, alpha = s.slotGlow)
        GL.glBindVertexArray(0)
    }
}
