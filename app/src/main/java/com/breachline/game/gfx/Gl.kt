package com.breachline.game.gfx

import java.nio.ByteBuffer
import java.nio.FloatBuffer

/**
 * The few OpenGL ES 3.0 calls the renderer needs. On the phone this is Android's GLES30; in desktop
 * tests it's LWJGL, so real frames can be rendered and checked without a device.
 */
interface Gl {
    fun createShader(type: Int): Int
    fun shaderSource(shader: Int, src: String)
    fun compileShader(shader: Int)
    fun shaderCompiled(shader: Int): Boolean
    fun shaderLog(shader: Int): String
    fun createProgram(): Int
    fun attachShader(program: Int, shader: Int)
    fun linkProgram(program: Int)
    fun programLinked(program: Int): Boolean
    fun programLog(program: Int): String
    fun useProgram(program: Int)
    fun uniformLocation(program: Int, name: String): Int

    fun genBuffer(): Int
    fun bindBuffer(target: Int, buffer: Int)
    fun bufferData(target: Int, data: FloatBuffer, usage: Int)
    fun genVertexArray(): Int
    fun deleteBuffer(id: Int)
    fun deleteVertexArray(id: Int)
    fun bindVertexArray(vao: Int)
    fun enableVertexAttribArray(index: Int)
    fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int)
    fun drawArrays(mode: Int, first: Int, count: Int)

    fun uniformMatrix4fv(location: Int, m: FloatArray)
    /** [count] matrices packed one after another in [m] (skeleton bones). */
    fun uniformMatrix4fvArray(location: Int, count: Int, m: FloatArray)
    fun uniform1f(location: Int, v: Float)
    fun uniform1i(location: Int, v: Int)
    fun uniform3f(location: Int, x: Float, y: Float, z: Float)
    fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float)
    fun uniform4fv(location: Int, count: Int, v: FloatArray)

    fun genTexture(): Int
    fun activeTexture(unit: Int)
    fun bindTexture(target: Int, texture: Int)
    fun texImage3D(target: Int, internalFormat: Int, w: Int, h: Int, depth: Int, format: Int, type: Int, data: ByteBuffer)
    fun texParameteri(target: Int, name: Int, value: Int)
    fun generateMipmap(target: Int)

    fun enable(cap: Int)
    fun disable(cap: Int)
    fun depthMask(flag: Boolean)
    fun blendFunc(src: Int, dst: Int)
    fun cullFace(mode: Int)
    fun clearColor(r: Float, g: Float, b: Float, a: Float)
    fun clear(mask: Int)
    fun viewport(x: Int, y: Int, w: Int, h: Int)
}

/** OpenGL constants (same values on every platform). */
object GL {
    const val VERTEX_SHADER = 0x8B31
    const val FRAGMENT_SHADER = 0x8B30
    const val ARRAY_BUFFER = 0x8892
    const val STATIC_DRAW = 0x88E4
    const val DYNAMIC_DRAW = 0x88E8
    const val FLOAT = 0x1406
    const val UNSIGNED_BYTE = 0x1401
    const val TRIANGLES = 0x0004
    const val TEXTURE_2D_ARRAY = 0x8C1A
    const val TEXTURE0 = 0x84C0
    const val RGBA = 0x1908
    const val RGBA8 = 0x8058
    const val TEXTURE_MIN_FILTER = 0x2801
    const val TEXTURE_MAG_FILTER = 0x2800
    const val TEXTURE_WRAP_S = 0x2802
    const val TEXTURE_WRAP_T = 0x2803
    const val LINEAR = 0x2601
    const val LINEAR_MIPMAP_LINEAR = 0x2703
    const val REPEAT = 0x2901
    const val DEPTH_TEST = 0x0B71
    const val CULL_FACE = 0x0B44
    const val BLEND = 0x0BE2
    const val BACK = 0x0405
    const val SRC_ALPHA = 0x0302
    const val ONE_MINUS_SRC_ALPHA = 0x0303
    const val ONE = 1
    const val COLOR_BUFFER_BIT = 0x4000
    const val DEPTH_BUFFER_BIT = 0x0100
}
