package com.gsampaio.bolao.printer

import android.opengl.Matrix
import kotlin.math.PI

internal const val DEGREES = (180 / PI).toFloat()

internal fun identity() = FloatArray(16).apply { Matrix.setIdentityM(this, 0) }
internal fun FloatArray.translate(x: Float, y: Float, z: Float) = Matrix.translateM(this, 0, x, y, z)
internal fun FloatArray.rotateX(radians: Float) = Matrix.rotateM(this, 0, radians * DEGREES, 1f, 0f, 0f)
internal fun FloatArray.rotateZ(radians: Float) = Matrix.rotateM(this, 0, radians * DEGREES, 0f, 0f, 1f)
internal fun FloatArray.look(from: V, at: V = V()) =
    Matrix.setLookAtM(this, 0, from.x, from.y, from.z, at.x, at.y, at.z, 0f, 1f, 0f)
internal fun FloatArray.product(a: FloatArray, b: FloatArray) = Matrix.multiplyMM(this, 0, a, 0, b, 0)
