package com.example.prismaphysics

import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

object MeshGenerator {

    fun generate(type: ShapeType, subdivisions: Int): MeshData {
        val seg = subdivisions.coerceIn(1, 16)
        return when (type) {
            ShapeType.CUBE -> createSubdividedCube(seg)
            ShapeType.PYRAMID -> createPyramid(seg)
            ShapeType.CONE -> createCone(seg)
            ShapeType.CYLINDER -> createCylinder(seg)
            ShapeType.THIN_PLANE -> createThinPlane(seg)
            ShapeType.SPHERE -> createCylinder(seg)
            ShapeType.TORUS, ShapeType.CUSTOM -> createSubdividedCube(2)
        }
    }

    private fun buildMesh(verts: MutableList<Float>, tris: MutableList<Int>): MeshData {
        val base = verts.toFloatArray()
        val edgeSet = LinkedHashSet<Pair<Int, Int>>()
        for (i in tris.indices step 3) {
            val a = tris[i]
            val b = tris[i + 1]
            val c = tris[i + 2]
            edgeSet.add(min(a, b) to max(a, b))
            edgeSet.add(min(b, c) to max(b, c))
            edgeSet.add(min(c, a) to max(c, a))
        }
        val edges = edgeSet.toList()
        val rest = FloatArray(edges.size) { idx ->
            val (i0, i1) = edges[idx]
            val dx = base[i0 * 3] - base[i1 * 3]
            val dy = base[i0 * 3 + 1] - base[i1 * 3 + 1]
            val dz = base[i0 * 3 + 2] - base[i1 * 3 + 2]
            sqrt(dx * dx + dy * dy + dz * dz)
        }
        return MeshData(base, base.copyOf(), FloatArray(base.size), tris.toIntArray(), edges, rest)
    }

    private fun createThinPlane(seg: Int): MeshData {
        val verts = mutableListOf<Float>()
        val tris = mutableListOf<Int>()
        val h = 0.05f
        for (layer in 0..1) {
            val y = if (layer == 0) h else -h
            for (z in 0..seg) {
                for (x in 0..seg) {
                    verts.add((x.toFloat() / seg - 0.5f) * 2f)
                    verts.add(y)
                    verts.add((z.toFloat() / seg - 0.5f) * 2f)
                }
            }
        }
        val row = seg + 1
        val layerSize = row * row
        for (z in 0 until seg) {
            for (x in 0 until seg) {
                val a = z * row + x
                val b = a + 1
                val c = a + row
                val d = c + 1
                tris.addAll(listOf(a, c, b, b, c, d))
                val ba = layerSize + a
                val bb = layerSize + b
                val bc = layerSize + c
                val bd = layerSize + d
                tris.addAll(listOf(ba, bb, bc, bb, bd, bc))
            }
        }
        return buildMesh(verts, tris)
    }

    private fun createSubdividedCube(seg: Int): MeshData {
        val verts = mutableListOf<Float>()
        val tris = mutableListOf<Int>()
        fun addFace(origin: Vec3, u: Vec3, v: Vec3) {
            val start = verts.size / 3
            for (j in 0..seg) {
                for (i in 0..seg) {
                    val p = origin + u * (i.toFloat() / seg) + v * (j.toFloat() / seg)
                    verts.addAll(listOf(p.x, p.y, p.z))
                }
            }
            val row = seg + 1
            for (j in 0 until seg) {
                for (i in 0 until seg) {
                    val a = start + j * row + i
                    val b = a + 1
                    val c = a + row
                    val d = c + 1
                    tris.addAll(listOf(a, b, c, b, d, c))
                }
            }
        }
        addFace(Vec3(-0.5f, -0.5f, 0.5f), Vec3(1f, 0f, 0f), Vec3(0f, 1f, 0f))
        addFace(Vec3(0.5f, -0.5f, -0.5f), Vec3(-1f, 0f, 0f), Vec3(0f, 1f, 0f))
        addFace(Vec3(-0.5f, 0.5f, 0.5f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, -1f))
        addFace(Vec3(-0.5f, -0.5f, -0.5f), Vec3(1f, 0f, 0f), Vec3(0f, 0f, 1f))
        addFace(Vec3(0.5f, -0.5f, 0.5f), Vec3(0f, 0f, -1f), Vec3(0f, 1f, 0f))
        addFace(Vec3(-0.5f, -0.5f, -0.5f), Vec3(0f, 0f, 1f), Vec3(0f, 1f, 0f))
        return buildMesh(verts, tris)
    }

    private fun createPyramid(seg: Int): MeshData {
        val verts = mutableListOf(
            0f, 0.8f, 0f,
            -0.6f, -0.5f, 0.6f,
            0.6f, -0.5f, 0.6f,
            0.6f, -0.5f, -0.6f,
            -0.6f, -0.5f, -0.6f
        )
        val tris = mutableListOf(0, 1, 2, 0, 2, 3, 0, 3, 4, 0, 4, 1, 1, 4, 3, 1, 3, 2)
        return buildMesh(verts, tris)
    }

    private fun createCone(seg: Int): MeshData {
        val slices = max(6, seg * 3)
        val verts = mutableListOf(0f, 0.8f, 0f, 0f, -0.5f, 0f)
        val tris = mutableListOf<Int>()
        for (i in 0 until slices) {
            val a = (2.0 * PI * i / slices).toFloat()
            verts.addAll(listOf(cos(a) * 0.6f, -0.5f, sin(a) * 0.6f))
        }
        for (i in 0 until slices) {
            val cur = 2 + i
            val next = 2 + (i + 1) % slices
            tris.addAll(listOf(0, next, cur, 1, cur, next))
        }
        return buildMesh(verts, tris)
    }

    private fun createCylinder(seg: Int): MeshData {
        val slices = max(8, seg * 3)
        val verts = mutableListOf(0f, 0.6f, 0f, 0f, -0.6f, 0f)
        val tris = mutableListOf<Int>()
        for (i in 0 until slices) {
            val a = (2.0 * PI * i / slices).toFloat()
            val x = cos(a) * 0.5f
            val z = sin(a) * 0.5f
            verts.addAll(listOf(x, 0.6f, z, x, -0.6f, z))
        }
        for (i in 0 until slices) {
            val t0 = 2 + i * 2
            val b0 = t0 + 1
            val t1 = 2 + ((i + 1) % slices) * 2
            val b1 = t1 + 1
            tris.addAll(listOf(0, t1, t0, 1, b0, b1, t0, t1, b0, t1, b1, b0))
        }
        return buildMesh(verts, tris)
    }

    fun loadObj(stream: InputStream): MeshData {
        val verts = mutableListOf<Float>()
        val tris = mutableListOf<Int>()
        BufferedReader(InputStreamReader(stream)).useLines { lines ->
            lines.forEach { raw ->
                val line = raw.trim()
                if (line.startsWith("v ")) {
                    val p = line.split(Regex("\\s+"))
                    if (p.size >= 4) {
                        verts.add(p[1].toFloat())
                        verts.add(p[2].toFloat())
                        verts.add(p[3].toFloat())
                    }
                } else if (line.startsWith("f ")) {
                    val p = line.split(Regex("\\s+")).drop(1)
                    val idx = p.map { it.substringBefore('/').toInt() - 1 }
                    for (i in 1 until idx.size - 1) {
                        tris.addAll(listOf(idx[0], idx[i], idx[i + 1]))
                    }
                }
            }
        }
        return buildMesh(verts, tris)
    }

    fun loadGlb(stream: InputStream): MeshData {
        val bytes = stream.readBytes()
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        if (magic != 0x46546C67) return createSubdividedCube(2)
        buf.int
        buf.int

        var jsonText = ""
        var binBytes = ByteArray(0)
        while (buf.remaining() >= 8) {
            val chunkLen = buf.int
            val chunkType = buf.int
            val chunkData = ByteArray(chunkLen)
            buf.get(chunkData)
            if (chunkType == 0x4E4F534A) {
                jsonText = String(chunkData, Charsets.UTF_8)
            } else if (chunkType == 0x004E4942) {
                binBytes = chunkData
            }
        }
        return parseGltfJsonAndBin(jsonText, binBytes)
    }

    fun loadGltf(stream: InputStream): MeshData {
        val jsonText = stream.bufferedReader().use { it.readText() }
        val root = JSONObject(jsonText)
        val buffers = root.optJSONArray("buffers")
        val uri = buffers?.optJSONObject(0)?.optString("uri", "") ?: ""
        val binBytes = if (uri.startsWith("data:")) {
            Base64.decode(uri.substringAfter(","), Base64.DEFAULT)
        } else {
            ByteArray(0)
        }
        return parseGltfJsonAndBin(jsonText, binBytes)
    }

    private fun parseGltfJsonAndBin(jsonText: String, binBytes: ByteArray): MeshData {
        if (jsonText.isEmpty() || binBytes.isEmpty()) return createSubdividedCube(2)
        val root = JSONObject(jsonText)
        val accessors = root.getJSONArray("accessors")
        val bufferViews = root.getJSONArray("bufferViews")
        val prim = root.getJSONArray("meshes")
            .getJSONObject(0)
            .getJSONArray("primitives")
            .getJSONObject(0)

        val posAccIdx = prim.getJSONObject("attributes").getInt("POSITION")
        val posAcc = accessors.getJSONObject(posAccIdx)
        val posBv = bufferViews.getJSONObject(posAcc.getInt("bufferView"))
        val posOffset = posBv.optInt("byteOffset", 0) + posAcc.optInt("byteOffset", 0)
        val posCount = posAcc.getInt("count")

        val bb = ByteBuffer.wrap(binBytes).order(ByteOrder.LITTLE_ENDIAN)
        val verts = mutableListOf<Float>()
        for (i in 0 until posCount) {
            val base = posOffset + i * 12
            verts.add(bb.getFloat(base))
            verts.add(bb.getFloat(base + 4))
            verts.add(bb.getFloat(base + 8))
        }

        val tris = mutableListOf<Int>()
        if (prim.has("indices")) {
            val idxAcc = accessors.getJSONObject(prim.getInt("indices"))
            val idxBv = bufferViews.getJSONObject(idxAcc.getInt("bufferView"))
            val idxOffset = idxBv.optInt("byteOffset", 0) + idxAcc.optInt("byteOffset", 0)
            val idxCount = idxAcc.getInt("count")
            val compType = idxAcc.getInt("componentType")

            for (i in 0 until idxCount) {
                val idx = when (compType) {
                    5123 -> bb.getShort(idxOffset + i * 2).toInt() and 0xFFFF
                    5125 -> bb.getInt(idxOffset + i * 4)
                    else -> bb.get(idxOffset + i).toInt() and 0xFF
                }
                tris.add(idx)
            }
        } else {
            for (i in 0 until posCount) tris.add(i)
        }
        return buildMesh(verts, tris)
    }
}
