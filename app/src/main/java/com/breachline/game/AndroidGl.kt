package com.breachline.game

import android.opengl.GLES30
import com.breachline.game.gfx.Gl
import java.nio.ByteBuffer
import java.nio.FloatBuffer

/** [Gl] backed by Android's OpenGL ES 3.0. */
class AndroidGl : Gl {
    private val one = IntArray(1)

    override fun createShader(type: Int) = GLES30.glCreateShader(type)
    override fun shaderSource(shader: Int, src: String) = GLES30.glShaderSource(shader, src)
    override fun compileShader(shader: Int) = GLES30.glCompileShader(shader)
    override fun shaderCompiled(shader: Int): Boolean {
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, one, 0)
        return one[0] != 0
    }
    override fun shaderLog(shader: Int): String = GLES30.glGetShaderInfoLog(shader)
    override fun createProgram() = GLES30.glCreateProgram()
    override fun attachShader(program: Int, shader: Int) = GLES30.glAttachShader(program, shader)
    override fun linkProgram(program: Int) = GLES30.glLinkProgram(program)
    override fun programLinked(program: Int): Boolean {
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, one, 0)
        return one[0] != 0
    }
    override fun programLog(program: Int): String = GLES30.glGetProgramInfoLog(program)
    override fun useProgram(program: Int) = GLES30.glUseProgram(program)
    override fun uniformLocation(program: Int, name: String) = GLES30.glGetUniformLocation(program, name)
    override fun genBuffer(): Int { GLES30.glGenBuffers(1, one, 0); return one[0] }
    override fun bindBuffer(target: Int, buffer: Int) = GLES30.glBindBuffer(target, buffer)
    override fun bufferData(target: Int, data: FloatBuffer, usage: Int) =
        GLES30.glBufferData(target, data.remaining() * 4, data, usage)
    override fun genVertexArray(): Int { GLES30.glGenVertexArrays(1, one, 0); return one[0] }
    override fun deleteBuffer(id: Int) { one[0] = id; GLES30.glDeleteBuffers(1, one, 0) }
    override fun deleteVertexArray(id: Int) { one[0] = id; GLES30.glDeleteVertexArrays(1, one, 0) }
    override fun bindVertexArray(vao: Int) = GLES30.glBindVertexArray(vao)
    override fun enableVertexAttribArray(index: Int) = GLES30.glEnableVertexAttribArray(index)
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) =
        GLES30.glVertexAttribPointer(index, size, type, normalized, stride, offset)
    override fun drawArrays(mode: Int, first: Int, count: Int) = GLES30.glDrawArrays(mode, first, count)
    override fun uniformMatrix4fv(location: Int, m: FloatArray) = GLES30.glUniformMatrix4fv(location, 1, false, m, 0)
    override fun uniformMatrix4fvArray(location: Int, count: Int, m: FloatArray) = GLES30.glUniformMatrix4fv(location, count, false, m, 0)
    override fun uniform1f(location: Int, v: Float) = GLES30.glUniform1f(location, v)
    override fun uniform1i(location: Int, v: Int) = GLES30.glUniform1i(location, v)
    override fun uniform3f(location: Int, x: Float, y: Float, z: Float) = GLES30.glUniform3f(location, x, y, z)
    override fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) = GLES30.glUniform4f(location, x, y, z, w)
    override fun uniform4fv(location: Int, count: Int, v: FloatArray) = GLES30.glUniform4fv(location, count, v, 0)
    override fun genTexture(): Int { GLES30.glGenTextures(1, one, 0); return one[0] }
    override fun activeTexture(unit: Int) = GLES30.glActiveTexture(unit)
    override fun bindTexture(target: Int, texture: Int) = GLES30.glBindTexture(target, texture)
    override fun texImage3D(target: Int, internalFormat: Int, w: Int, h: Int, depth: Int, format: Int, type: Int, data: ByteBuffer) =
        GLES30.glTexImage3D(target, 0, internalFormat, w, h, depth, 0, format, type, data)
    override fun texParameteri(target: Int, name: Int, value: Int) = GLES30.glTexParameteri(target, name, value)
    override fun generateMipmap(target: Int) = GLES30.glGenerateMipmap(target)
    override fun enable(cap: Int) = GLES30.glEnable(cap)
    override fun disable(cap: Int) = GLES30.glDisable(cap)
    override fun depthMask(flag: Boolean) = GLES30.glDepthMask(flag)
    override fun blendFunc(src: Int, dst: Int) = GLES30.glBlendFunc(src, dst)
    override fun cullFace(mode: Int) = GLES30.glCullFace(mode)
    override fun clearColor(r: Float, g: Float, b: Float, a: Float) = GLES30.glClearColor(r, g, b, a)
    override fun clear(mask: Int) = GLES30.glClear(mask)
    override fun viewport(x: Int, y: Int, w: Int, h: Int) = GLES30.glViewport(x, y, w, h)
}
