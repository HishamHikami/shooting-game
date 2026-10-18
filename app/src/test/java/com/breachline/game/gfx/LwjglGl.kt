package com.breachline.game.gfx

import org.lwjgl.opengles.GLES20
import org.lwjgl.opengles.GLES30
import java.nio.ByteBuffer
import java.nio.FloatBuffer

/** Desktop implementation of [Gl] for rendering tests. */
class LwjglGl : Gl {
    override fun createShader(type: Int) = GLES20.glCreateShader(type)
    override fun shaderSource(shader: Int, src: String) = GLES20.glShaderSource(shader, src)
    override fun compileShader(shader: Int) = GLES20.glCompileShader(shader)
    override fun shaderCompiled(shader: Int) = GLES20.glGetShaderi(shader, GLES20.GL_COMPILE_STATUS) != 0
    override fun shaderLog(shader: Int): String = GLES20.glGetShaderInfoLog(shader)
    override fun createProgram() = GLES20.glCreateProgram()
    override fun attachShader(program: Int, shader: Int) = GLES20.glAttachShader(program, shader)
    override fun linkProgram(program: Int) = GLES20.glLinkProgram(program)
    override fun programLinked(program: Int) = GLES20.glGetProgrami(program, GLES20.GL_LINK_STATUS) != 0
    override fun programLog(program: Int): String = GLES20.glGetProgramInfoLog(program)
    override fun useProgram(program: Int) = GLES20.glUseProgram(program)
    override fun uniformLocation(program: Int, name: String) = GLES20.glGetUniformLocation(program, name)
    override fun genBuffer() = GLES20.glGenBuffers()
    override fun bindBuffer(target: Int, buffer: Int) = GLES20.glBindBuffer(target, buffer)
    override fun bufferData(target: Int, data: FloatBuffer, usage: Int) = GLES20.glBufferData(target, data, usage)
    override fun genVertexArray() = GLES30.glGenVertexArrays()
    override fun deleteBuffer(id: Int) = GLES20.glDeleteBuffers(id)
    override fun deleteVertexArray(id: Int) = GLES30.glDeleteVertexArrays(id)
    override fun bindVertexArray(vao: Int) = GLES30.glBindVertexArray(vao)
    override fun enableVertexAttribArray(index: Int) = GLES20.glEnableVertexAttribArray(index)
    override fun vertexAttribPointer(index: Int, size: Int, type: Int, normalized: Boolean, stride: Int, offset: Int) =
        GLES20.glVertexAttribPointer(index, size, type, normalized, stride, offset.toLong())
    override fun drawArrays(mode: Int, first: Int, count: Int) = GLES20.glDrawArrays(mode, first, count)
    override fun uniformMatrix4fv(location: Int, m: FloatArray) = GLES20.glUniformMatrix4fv(location, false, m)
    override fun uniformMatrix4fvArray(location: Int, count: Int, m: FloatArray) = GLES20.glUniformMatrix4fv(location, false, m.copyOf(count * 16))
    override fun uniform1f(location: Int, v: Float) = GLES20.glUniform1f(location, v)
    override fun uniform1i(location: Int, v: Int) = GLES20.glUniform1i(location, v)
    override fun uniform3f(location: Int, x: Float, y: Float, z: Float) = GLES20.glUniform3f(location, x, y, z)
    override fun uniform4f(location: Int, x: Float, y: Float, z: Float, w: Float) = GLES20.glUniform4f(location, x, y, z, w)
    override fun uniform4fv(location: Int, count: Int, v: FloatArray) = GLES20.glUniform4fv(location, v.copyOf(count * 4))
    override fun genTexture() = GLES20.glGenTextures()
    override fun activeTexture(unit: Int) = GLES20.glActiveTexture(unit)
    override fun bindTexture(target: Int, texture: Int) = GLES20.glBindTexture(target, texture)
    override fun texImage3D(target: Int, internalFormat: Int, w: Int, h: Int, depth: Int, format: Int, type: Int, data: ByteBuffer) =
        GLES30.glTexImage3D(target, 0, internalFormat, w, h, depth, 0, format, type, data)
    override fun texParameteri(target: Int, name: Int, value: Int) = GLES20.glTexParameteri(target, name, value)
    override fun generateMipmap(target: Int) = GLES20.glGenerateMipmap(target)
    override fun enable(cap: Int) = GLES20.glEnable(cap)
    override fun disable(cap: Int) = GLES20.glDisable(cap)
    override fun depthMask(flag: Boolean) = GLES20.glDepthMask(flag)
    override fun blendFunc(src: Int, dst: Int) = GLES20.glBlendFunc(src, dst)
    override fun cullFace(mode: Int) = GLES20.glCullFace(mode)
    override fun clearColor(r: Float, g: Float, b: Float, a: Float) = GLES20.glClearColor(r, g, b, a)
    override fun clear(mask: Int) = GLES20.glClear(mask)
    override fun viewport(x: Int, y: Int, w: Int, h: Int) = GLES20.glViewport(x, y, w, h)
}
