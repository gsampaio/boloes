package com.gsampaio.bolao.printer

import android.content.res.Resources
import android.graphics.Bitmap
import android.opengl.GLES30 as GL
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.random.Random

/** These resources belong to one GLSurfaceView context and are rebuilt on context loss. */
internal fun floats(count: Int): FloatBuffer =
    ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

internal class Program(resources: Resources, vertex: Int, fragment: Int) {
    private val id = GL.glCreateProgram()
    private val locations = mutableMapOf<String, Int>()

    init {
        fun attach(asset: Int, type: Int) {
            val shader = GL.glCreateShader(type)
            GL.glShaderSource(shader, resources.openRawResource(asset).bufferedReader().use { it.readText() })
            GL.glCompileShader(shader)
            val status = IntArray(1)
            GL.glGetShaderiv(shader, GL.GL_COMPILE_STATUS, status, 0)
            check(status[0] != 0) { "${resources.getResourceName(asset)}: ${GL.glGetShaderInfoLog(shader)}" }
            GL.glAttachShader(id, shader)
            GL.glDeleteShader(shader)
        }
        attach(vertex, GL.GL_VERTEX_SHADER)
        attach(fragment, GL.GL_FRAGMENT_SHADER)
        GL.glLinkProgram(id)
        val status = IntArray(1)
        GL.glGetProgramiv(id, GL.GL_LINK_STATUS, status, 0)
        check(status[0] != 0) { GL.glGetProgramInfoLog(id) }
    }

    fun use() = GL.glUseProgram(id)
    operator fun get(name: String) = locations.getOrPut(name) { GL.glGetUniformLocation(id, name) }
    fun set(name: String, x: Int) = GL.glUniform1i(get(name), x)
    fun set(name: String, x: Float) = GL.glUniform1f(get(name), x)
    fun set(name: String, v: V) = GL.glUniform3f(get(name), v.x, v.y, v.z)
    fun set(name: String, m: FloatArray) = GL.glUniformMatrix4fv(get(name), 1, false, m, 0)
    fun rgb(name: String, rgb: Int) =
        GL.glUniform3f(get(name), (rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f)
}

internal class Mesh(
    vertices: FloatArray,
    private val mode: Int = GL.GL_TRIANGLES,
    instanced: Boolean = false,
) {
    private val count = vertices.size / STRIDE
    private val vao = IntArray(1).also { GL.glGenVertexArrays(1, it, 0) }[0]
    private val vbo = IntArray(2).also { GL.glGenBuffers(if (instanced) 2 else 1, it, 0) }

    constructor(build: Shape.() -> Unit) : this(Shape().apply(build).vertices)

    init {
        GL.glBindVertexArray(vao)
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo[0])
        val buffer = floats(vertices.size).apply { put(vertices); rewind() }
        GL.glBufferData(GL.GL_ARRAY_BUFFER, vertices.size * 4, buffer,
            if (mode == GL.GL_TRIANGLE_STRIP) GL.GL_STREAM_DRAW else GL.GL_STATIC_DRAW)
        for (i in 0..2) {
            GL.glEnableVertexAttribArray(i)
            GL.glVertexAttribPointer(i, 4 - i, GL.GL_FLOAT, false, STRIDE * 4, intArrayOf(0, 16, 28)[i])
        }
        if (instanced) {
            GL.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo[1])
            for (i in 0..3) {
                GL.glEnableVertexAttribArray(3 + i)
                GL.glVertexAttribPointer(3 + i, 4, GL.GL_FLOAT, false, 64, i * 16)
                GL.glVertexAttribDivisor(3 + i, 1)
            }
        }
        GL.glBindVertexArray(0)
    }

    fun upload(data: FloatBuffer, instances: Boolean = false) {
        data.flip()
        GL.glBindBuffer(GL.GL_ARRAY_BUFFER, vbo[if (instances) 1 else 0])
        GL.glBufferData(GL.GL_ARRAY_BUFFER, data.remaining() * 4, data, GL.GL_STREAM_DRAW)
    }

    fun draw(instances: Int = 0) {
        GL.glBindVertexArray(vao)
        if (instances > 0) GL.glDrawArraysInstanced(mode, 0, count, instances)
        else GL.glDrawArrays(mode, 0, count)
    }
}

internal class Texture {
    private val id = IntArray(1).also { GL.glGenTextures(1, it, 0) }[0]

    init {
        bind()
        parameter(GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR)
        parameter(GL.GL_TEXTURE_MAG_FILTER, GL.GL_LINEAR)
        parameter(GL.GL_TEXTURE_WRAP_S, GL.GL_CLAMP_TO_EDGE)
        parameter(GL.GL_TEXTURE_WRAP_T, GL.GL_CLAMP_TO_EDGE)
    }

    fun bind(unit: Int = 0) {
        GL.glActiveTexture(GL.GL_TEXTURE0 + unit)
        GL.glBindTexture(GL.GL_TEXTURE_2D, id)
    }

    private fun parameter(key: Int, value: Int) = GL.glTexParameteri(GL.GL_TEXTURE_2D, key, value)

    fun allocate(width: Int, height: Int, roll: Boolean = false) {
        bind()
        GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, GL.GL_RGBA8, width, height)
        if (roll) parameter(GL.GL_TEXTURE_WRAP_T, GL.GL_REPEAT)
    }

    fun paint(bitmap: Bitmap, y: Int = 0) {
        bind()
        GLUtils.texSubImage2D(GL.GL_TEXTURE_2D, 0, 0, y, bitmap)
    }

    fun grain() {
        bind()
        val data = ByteBuffer.allocateDirect(256 * 256)
        val random = Random(2468)
        repeat(data.capacity()) { data.put(random.nextInt(110, 181).toByte()) }
        data.rewind()
        GL.glTexImage2D(GL.GL_TEXTURE_2D, 0, GL.GL_R8, 256, 256, 0, GL.GL_RED, GL.GL_UNSIGNED_BYTE, data)
        parameter(GL.GL_TEXTURE_MIN_FILTER, GL.GL_LINEAR_MIPMAP_LINEAR)
        parameter(GL.GL_TEXTURE_WRAP_S, GL.GL_REPEAT)
        parameter(GL.GL_TEXTURE_WRAP_T, GL.GL_REPEAT)
        GL.glGenerateMipmap(GL.GL_TEXTURE_2D)
    }

    fun attachDepth(size: Int) {
        bind()
        GL.glTexStorage2D(GL.GL_TEXTURE_2D, 1, GL.GL_DEPTH_COMPONENT24, size, size)
        parameter(GL.GL_TEXTURE_COMPARE_MODE, GL.GL_COMPARE_REF_TO_TEXTURE)
        parameter(GL.GL_TEXTURE_COMPARE_FUNC, GL.GL_LEQUAL)
        GL.glFramebufferTexture2D(GL.GL_FRAMEBUFFER, GL.GL_DEPTH_ATTACHMENT, GL.GL_TEXTURE_2D, id, 0)
    }
}

internal class Shadows(private val size: Int) {
    private val buffer = IntArray(1).also { GL.glGenFramebuffers(1, it, 0) }[0]
    val depth = Texture()
    init {
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, buffer)
        depth.attachDepth(size)
        GL.glDrawBuffers(1, intArrayOf(GL.GL_NONE), 0)
        GL.glReadBuffer(GL.GL_NONE)
        check(GL.glCheckFramebufferStatus(GL.GL_FRAMEBUFFER) == GL.GL_FRAMEBUFFER_COMPLETE)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
    }

    fun begin() {
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, buffer)
        GL.glViewport(0, 0, size, size)
        GL.glDepthMask(true)
        GL.glClear(GL.GL_DEPTH_BUFFER_BIT)
        GL.glDisable(GL.GL_BLEND)
        GL.glEnable(GL.GL_POLYGON_OFFSET_FILL)
        GL.glPolygonOffset(2f, 2f)
    }

    fun end(width: Int, height: Int) {
        GL.glDisable(GL.GL_POLYGON_OFFSET_FILL)
        GL.glEnable(GL.GL_BLEND)
        GL.glBindFramebuffer(GL.GL_FRAMEBUFFER, 0)
        GL.glViewport(0, 0, width, height)
    }
}
