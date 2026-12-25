package com.example.prismaphysics

enum class ShapeType { CUBE, SPHERE, CYLINDER, THIN_PLANE, PYRAMID, TORUS, CONE, CUSTOM }
enum class MaterialType { RIGID, CLOTH, METAL }
enum class GizmoMode { MOVE, ROTATE, SCALE }

data class Vec3(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f) {
    fun copyOf() = Vec3(x, y, z)
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun length(): Float = kotlin.math.sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val len = length().coerceAtLeast(1e-6f)
        return Vec3(x / len, y / len, z / len)
    }
}

data class MeshData(
    val baseVertices: FloatArray,      // Saved for Reset
    var currentVertices: FloatArray,   // Deformed in real time
    var velocities: FloatArray,        // Per-vertex velocity for Cloth/Metal
    val indices: IntArray,
    val edges: List<Pair<Int, Int>>,   // Spring constraints
    val restLengths: FloatArray
)

data class MaterialSettings(
    var type: MaterialType = MaterialType.RIGID,
    var clothFaces: Int = 4,               // Subdivision density for Cloth
    var metalStructuralIntegrity: Float = 0.6f, // 0.0 (soft foil) -> 1.0 (hard steel)
    var metalVertexDensity: Int = 4        // Subdivision density for Metal
)

data class SceneObject(
    val id: String,
    var name: String,
    var shapeType: ShapeType,
    var position: Vec3 = Vec3(),
    var rotation: Vec3 = Vec3(),           // Euler degrees (pitch, yaw, roll)
    var scale: Vec3 = Vec3(1f, 1f, 1f),
    var mass: Float = 5.0f,
    var initialSpeed: Float = 0f,          // m/s
    var velocityArrowDir: Vec3 = Vec3(0f, 0f, 1f), // Local/target arrow direction
    var linearVelocity: Vec3 = Vec3(),
    var material: MaterialSettings = MaterialSettings(),
    var mesh: MeshData,
    var groupId: String? = null
)

data class SceneGroup(
    val id: String,
    var name: String,
    val memberIds: MutableList<String> = mutableListOf(),
    var groupSpeed: Float = 0f             // Convenience slider to apply identical speed to members
)

data class CameraObject(
    val id: String,
    var name: String,
    var position: Vec3 = Vec3(0f, 3f, 8f),
    var rotation: Vec3 = Vec3(-15f, 0f, 0f), // Locked until user edits
    var fov: Float = 55f,
    var linkedObjectId: String? = null,
    var linkedGroupId: String? = null,
    var localOffset: Vec3 = Vec3(0f, 2f, 6f) // Offset relative to linked target
)
