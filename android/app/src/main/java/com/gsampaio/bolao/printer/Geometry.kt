package com.gsampaio.bolao.printer

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal const val HALF_PI = (PI / 2).toFloat()
internal const val STRIDE = 9 // xyz, baked shade, normal, uv

internal data class V(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(b: V) = V(x + b.x, y + b.y, z + b.z)
    operator fun minus(b: V) = V(x - b.x, y - b.y, z - b.z)
    operator fun times(k: Float) = V(x * k, y * k, z * k)
    fun cross(b: V) = V(y * b.z - z * b.y, z * b.x - x * b.z, x * b.y - y * b.x)
    val length2 get() = x * x + y * y + z * z
    fun unit() = if (length2 > 1e-14f) this * (1 / sqrt(length2)) else this
}

/** Two-sided triangle lists. Smooth normals are accumulated before splitting the grid into triangles. */
internal class Shape {
    private var data = FloatArray(STRIDE * 128)
    private var used = 0
    val vertices get() = data.copyOf(used)
    var offset = V()
    var rotation: (V) -> V = { it }

    private fun vertex(point: V, normal: V, uv: V? = null) {
        val p = rotation(point) + offset
        val n = rotation(normal)
        if (used + STRIDE > data.size) data = data.copyOf(data.size * 2)
        data[used++] = p.x
        data[used++] = p.y
        data[used++] = p.z
        data[used++] = 1f
        data[used++] = n.x
        data[used++] = n.y
        data[used++] = n.z
        data[used++] = uv?.x ?: (point.x + point.z) * 1.6f
        data[used++] = uv?.y ?: (point.y + point.z * .6f) * 1.6f
    }

    fun triangle(a: V, b: V, c: V, na: V? = null, nb: V? = na, nc: V? = na) {
        val cross = (b - a).cross(c - a)
        if (cross.length2 < 1e-14f) return
        val n = na ?: cross.unit()
        vertex(a, n)
        vertex(b, nb ?: n)
        vertex(c, nc ?: n)
    }

    private fun grid(rows: List<List<V>>, closed: Boolean = false) {
        val h = rows.size
        val w = rows.first().size
        val normals = Array(h) { Array(w) { V() } }
        for (i in 0 until h - 1) for (j in 0 until w - 1) {
            val a = rows[i][j]
            val b = rows[i][j + 1]
            val c = rows[i + 1][j]
            val d = rows[i + 1][j + 1]
            val n1 = (b - a).cross(c - a)
            val n2 = (b - c).cross(d - c)
            normals[i][j] += n1
            normals[i][j + 1] += n1 + n2
            normals[i + 1][j] += n1 + n2
            normals[i + 1][j + 1] += n2
        }
        for (row in normals) {
            if (closed) {
                val average = row.first() + row.last()
                row[0] = average
                row[w - 1] = average
            }
            for (i in row.indices) row[i] = row[i].unit()
        }
        for (i in 0 until h - 1) for (j in 0 until w - 1) {
            val top = normals[i]
            val bottom = normals[i + 1]
            triangle(rows[i][j], rows[i][j + 1], rows[i + 1][j], top[j], top[j + 1], bottom[j])
            triangle(rows[i][j + 1], rows[i + 1][j + 1], rows[i + 1][j], top[j + 1], bottom[j + 1], bottom[j])
        }
    }

    private fun fan(points: List<V>, n: V) {
        for (i in 1 until points.lastIndex) triangle(points[0], points[i], points[i + 1], n)
    }

    fun loft(zs: List<Float>, section: (Float) -> List<V>) {
        val rows = zs.map(section)
        grid(rows)
        fan(rows.first(), V(z = 1f))
        fan(rows.last(), V(z = -1f))
    }

    fun box(size: V, center: V) {
        val h = listOf(V(x = size.x / 2), V(y = size.y / 2), V(z = size.z / 2))
        for (axis in 0..2) for (side in listOf(-1f, 1f)) {
            val u = h[(axis + 1) % 3]
            val v = h[(axis + 2) % 3]
            val normal = h[axis] * side
            val m = center + normal
            fan(listOf(m - u - v, m + u - v, m + u + v, m - u + v), normal.unit())
        }
    }

    fun plate(w: Float, h: Float, radius: Float, depth: Float, bevel: Float = 0f, center: V = V()) {
        fun ring(inset: Float, z: Float): List<V> {
            val r = maxOf(radius - inset, .0005f)
            val x = w / 2 - inset - r
            val y = h / 2 - inset - r
            val points = mutableListOf<V>()
            for ((k, corner) in listOf(V(x, y), V(-x, y), V(-x, -y), V(x, -y)).withIndex()) {
                for (i in 0..6) {
                    val a = (k + i / 6f) * HALF_PI
                    points += center + corner + V(cos(a) * r, sin(a) * r, z)
                }
            }
            return points + points.first()
        }
        val rows = mutableListOf(ring(0f, 0f), ring(0f, depth))
        if (bevel > 0f) for (i in 1..4) {
            val angle = i / 4f * HALF_PI
            rows.add(ring(bevel * (1 - cos(angle)), depth + bevel * sin(angle)))
        }
        grid(rows, closed = true)
        fan(rows.last().dropLast(1), V(z = 1f))
    }

    fun quad(w: Float, h: Float, c: V = V()) {
        val a = c + V(-w / 2, -h / 2)
        val b = c + V(w / 2, -h / 2)
        val d = c + V(-w / 2, h / 2)
        val e = c + V(w / 2, h / 2)
        val n = V(z = 1f)
        vertex(a, n, V(0f, 1f))
        vertex(b, n, V(1f, 1f))
        vertex(e, n, V(1f, 0f))
        vertex(a, n, V(0f, 1f))
        vertex(e, n, V(1f, 0f))
        vertex(d, n, V(0f, 0f))
    }

    fun floor(w: Float, depth: Float, center: V = V()) {
        offset = center
        rotation = { V(it.x, it.z, -it.y) }
        quad(w, depth)
    }

    fun coin(r: Float = .19f, thickness: Float = .05f) {
        val up = V(y = thickness / 2)
        val rim = V(-1f, -1f)
        fun point(i: Int) = V(x = cos(i * 4 * HALF_PI / 30), z = sin(i * 4 * HALF_PI / 30))
        fun uv(v: V) = V(v.x * .5f + .5f, v.z * .5f + .5f)
        repeat(30) { i ->
            val a = point(i)
            val b = point(i + 1)
            vertex(a * r - up, a, rim)
            vertex(b * r - up, b, rim)
            vertex(b * r + up, b, rim)
            vertex(a * r - up, a, rim)
            vertex(b * r + up, b, rim)
            vertex(a * r + up, a, rim)
            for (side in listOf(1f, -1f)) {
                val n = V(y = side)
                vertex(up * side, n, V(.5f, .5f))
                vertex(a * r + up * side, n, uv(a))
                vertex(b * r + up * side, n, uv(b))
            }
        }
    }
}
