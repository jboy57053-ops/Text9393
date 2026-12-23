package com.example.prismaphysics

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.sqrt

class GLRenderer(
    private val getObjects: () -> List<SceneObject>,
    private val getGroups: () -> List<SceneGroup>,
    private val getCameras: () -> List<CameraObject>,
    private val getActiveCameraId: () -> String,
    private val getSelectedObjectId: () -> String?,
    private val onTick: () -> Unit
) : GLSurfaceView.Renderer {

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var program = 0
    private var uMvpLoc = -1
    private var uColorLoc = -1
    private var uLightDirLoc = -1

    private val vertexShaderCode = """
        #version 300 es
        layout(location = 0) in vec3 aPos;
        layout(location = 1) in vec3 aNormal;
        uniform mat4 uMVP;
        uniform vec3 uLightDir;
        out float vDiff;
        void main() {
            gl_Position = uMVP * vec4(aPos, 1.0);
            float len = length(aNormal);
            vec3 n = len > 0.0001 ? (aNormal / len) : vec3(0.0, 1.0, 0.0);
            float ndotl = max(dot(n, normalize(uLightDir)), 0.30);
            vDiff = ndotl;
        }
    """.trimIndent()

    private val fragmentShaderCode = """
        #version 300 es
        precision mediump float;
        in float vDiff;
        uniform vec4 uColor;
        out vec4 fragColor;
        void main() {
            fragColor = vec4(uColor.rgb * vDiff, uColor.a);
        }
    """.trimIndent()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.10f, 0.11f, 0.13f, 1f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        program = linkProgram(
            compileShader(GLES30.GL_VERTEX_SHADER, vertexShaderCode),
            compileShader(GLES30.GL_FRAGMENT_SHADER, fragmentShaderCode)
        )
        uMvpLoc = GLES30.glGetUniformLocation(program, "uMVP")
        uColorLoc = GLES30.glGetUniformLocation(program, "uColor")
        uLightDirLoc = GLES30.glGetUniformLocation(program, "uLightDir")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 55f, aspect, 0.1f, 200f)
    }

    override fun onDrawFrame(gl: GL10?) {
        onTick()

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        if (program == 0) return
        GLES30.glUseProgram(program)
        GLES30.glUniform3f(uLightDirLoc, 0.4f, 0.8f, 0.5f)

        val objects = getObjects().toList()
        val groups = getGroups().toList()
        val cameras = getCameras().toList()
        val activeCam = cameras.firstOrNull { it.id == getActiveCameraId() } ?: cameras.firstOrNull()

        if (activeCam != null) {
            updateLinkedCamera(activeCam, objects, groups)
            buildCameraView(activeCam)
        } else {
            Matrix.setLookAtM(viewMatrix, 0, 0f, 3f, 8f, 0f, 0f, 0f, 0f, 1f, 0f)
        }

        drawGroundGrid()

        val selectedId = getSelectedObjectId()
        for (obj in objects) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, obj.position.x, obj.position.y, obj.position.z)
            Matrix.rotateM(modelMatrix, 0, obj.rotation.y, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, obj.rotation.x, 1f, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, obj.rotation.z, 0f, 0f, 1f)
            Matrix.scaleM(modelMatrix, 0, obj.scale.x, obj.scale.y, obj.scale.z)

            val vp = FloatArray(16)
            Matrix.multiplyMM(vp, 0, projMatrix, 0, viewMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vp, 0, modelMatrix, 0)

            val color = when {
                obj.id == selectedId -> floatArrayOf(1.0f, 0.82f, 0.25f, 1f)
                obj.material.type == MaterialType.CLOTH -> floatArrayOf(0.25f, 0.72f, 0.95f, 1f)
                obj.material.type == MaterialType.METAL -> floatArrayOf(0.72f, 0.76f, 0.82f, 1f)
                else -> floatArrayOf(0.85f, 0.42f, 0.35f, 1f)
            }
            drawMesh(obj.mesh, color)

            if (obj.initialSpeed > 0f || obj.id == selectedId) {
                drawVelocityArrow(obj, vp)
            }
        }
    }

    private fun updateLinkedCamera(cam: CameraObject, objects: List<SceneObject>, groups: List<SceneGroup>) {
        val target: Vec3? = when {
            cam.linkedObjectId != null -> objects.firstOrNull { it.id == cam.linkedObjectId }?.position
            cam.linkedGroupId != null -> {
                val grp = groups.firstOrNull { it.id == cam.linkedGroupId }
                val members = objects.filter { grp?.memberIds?.contains(it.id) == true }
                if (members.isNotEmpty()) {
                    Vec3(
                        members.map { it.position.x }.average().toFloat(),
                        members.map { it.position.y }.average().toFloat(),
                        members.map { it.position.z }.average().toFloat()
                    )
                } else null
            }
            else -> null
        }
        if (target != null) {
            cam.position = target + cam.localOffset
        }
    }

    private fun buildCameraView(cam: CameraObject) {
        val rotMat = FloatArray(16)
        Matrix.setIdentityM(rotMat, 0)
        Matrix.rotateM(rotMat, 0, -cam.rotation.y, 0f, 1f, 0f)
        Matrix.rotateM(rotMat, 0, -cam.rotation.x, 1f, 0f, 0f)
        val forward = floatArrayOf(0f, 0f, -1f, 1f)
        val dir = FloatArray(4)
        Matrix.multiplyMV(dir, 0, rotMat, 0, forward, 0)

        val eyeX = cam.position.x
        val eyeY = cam.position.y
        val eyeZ = cam.position.z
        Matrix.setLookAtM(
            viewMatrix, 0,
            eyeX, eyeY, eyeZ,
            eyeX + dir[0], eyeY + dir[1], eyeZ + dir[2],
            0f, 1f, 0f
        )
    }

    private fun drawMesh(mesh: MeshData, color: FloatArray) {
        if (mesh.indices.isEmpty() || mesh.currentVertices.isEmpty()) return
        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform4fv(uColorLoc, 1, color, 0)

        val verts = mesh.currentVertices
        val vb = floatBufferOf(verts)
        val nb = floatBufferOf(computeFlatNormals(verts, mesh.indices))
        val sb = shortBufferOf(mesh.indices)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, vb)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 0, nb)

        GLES30.glDrawElements(GLES30.GL_TRIANGLES, mesh.indices.size, GLES30.GL_UNSIGNED_SHORT, sb)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
    }

    private fun drawVelocityArrow(obj: SceneObject, vp: FloatArray) {
        val dir = obj.velocityArrowDir.normalized()
        val len = (obj.initialSpeed * 0.25f).coerceIn(0.6f, 3.0f)
        val tip = obj.position + dir * len
        val lineVerts = floatArrayOf(obj.position.x, obj.position.y, obj.position.z, tip.x, tip.y, tip.z)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vp, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform4fv(uColorLoc, 1, floatArrayOf(0.15f, 1.0f, 0.45f, 1f), 0)

        val vb = floatBufferOf(lineVerts)
        val nb = floatBufferOf(floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f))
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, vb)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 0, nb)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, 2)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
    }

    private fun drawGroundGrid() {
        val lines = ArrayList<Float>()
        val normals = ArrayList<Float>()
        val y = -2.0f
        for (i in -10..10) {
            val f = i.toFloat()
            lines.addAll(listOf(f, y, -10f, f, y, 10f, -10f, y, f, 10f, y, f))
            repeat(4) { normals.addAll(listOf(0f, 1f, 0f)) }
        }
        val vp = FloatArray(16)
        Matrix.multiplyMM(vp, 0, projMatrix, 0, viewMatrix, 0)
        GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, vp, 0)
        GLES30.glUniform4fv(uColorLoc, 1, floatArrayOf(0.32f, 0.35f, 0.40f, 1f), 0)

        val vb = floatBufferOf(lines.toFloatArray())
        val nb = floatBufferOf(normals.toFloatArray())
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 0, vb)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 0, nb)
        GLES30.glDrawArrays(GLES30.GL_LINES, 0, lines.size / 3)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
    }

    private fun computeFlatNormals(verts: FloatArray, indices: IntArray): FloatArray {
        val normals = FloatArray(verts.size)
        for (i in 0 until indices.size - 2 step 3) {
            val i0 = indices[i] * 3
            val i1 = indices[i + 1] * 3
            val i2 = indices[i + 2] * 3
            if (i0 + 2 >= verts.size || i1 + 2 >= verts.size || i2 + 2 >= verts.size) continue
            val ux = verts[i1] - verts[i0]
            val uy = verts[i1 + 1] - verts[i0 + 1]
            val uz = verts[i1 + 2] - verts[i0 + 2]
            val vx = verts[i2] - verts[i0]
            val vy = verts[i2 + 1] - verts[i0 + 1]
            val vz = verts[i2 + 2] - verts[i0 + 2]
            val nx = uy * vz - uz * vy
            val ny = uz * vx - ux * vz
            val nz = ux * vy - uy * vx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 1e-6f) {
                val inv = 1f / len
                for (k in intArrayOf(i0, i1, i2)) {
                    normals[k] += nx * inv
                    normals[k + 1] += ny * inv
                    normals[k + 2] += nz * inv
                }
            }
        }
        return normals
    }

    private fun floatBufferOf(arr: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(arr.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(arr)
            position(0)
        }

    private fun shortBufferOf(arr: IntArray): ShortBuffer =
        ByteBuffer.allocateDirect(arr.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer().apply {
            for (v in arr) put(v.toShort())
            position(0)
        }

    private fun compileShader(type: Int, src: String): Int =
        GLES30.glCreateShader(type).also {
            GLES30.glShaderSource(it, src)
            GLES30.glCompileShader(it)
        }

    private fun linkProgram(vs: Int, fs: Int): Int =
        GLES30.glCreateProgram().also {
            GLES30.glAttachShader(it, vs)
            GLES30.glAttachShader(it, fs)
            GLES30.glLinkProgram(it)
        }
}
