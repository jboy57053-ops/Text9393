package com.example.prismaphysics

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class SavedSimSummary(
    val id: String,
    val name: String,
    val shapeCount: Int
)

object SimulationStorage {
    private fun dir(ctx: Context): File = File(ctx.filesDir, "simulations").apply { mkdirs() }

    fun meshTypeFor(type: ShapeType): ShapeType = when (type) {
        ShapeType.SPHERE -> ShapeType.CYLINDER
        ShapeType.TORUS -> ShapeType.CUSTOM
        else -> type
    }

    fun list(ctx: Context): List<SavedSimSummary> =
        dir(ctx).listFiles { f -> f.extension == "json" }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { file ->
                runCatching {
                    val json = JSONObject(file.readText())
                    SavedSimSummary(
                        id = file.nameWithoutExtension,
                        name = json.optString("name", file.nameWithoutExtension),
                        shapeCount = json.optJSONArray("objects")?.length() ?: 0
                    )
                }.getOrNull()
            } ?: emptyList()

    fun save(ctx: Context, id: String, name: String, objects: List<SceneObject>) {
        val arr = JSONArray()
        for (o in objects) {
            arr.put(JSONObject().apply {
                put("id", o.id)
                put("name", o.name)
                put("shapeType", o.shapeType.name)
                put("x", o.position.x); put("y", o.position.y); put("z", o.position.z)
                put("sx", o.scale.x); put("sy", o.scale.y); put("sz", o.scale.z)
                put("mass", o.mass)
            })
        }
        val root = JSONObject().apply {
            put("name", name)
            put("objects", arr)
        }
        File(dir(ctx), "$id.json").writeText(root.toString())
    }

    fun loadObjects(ctx: Context, id: String): List<SceneObject> {
        val file = File(dir(ctx), "$id.json")
        if (!file.exists()) return emptyList()
        val root = JSONObject(file.readText())
        val arr = root.optJSONArray("objects") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val j = arr.getJSONObject(i)
            val type = runCatching { ShapeType.valueOf(j.optString("shapeType", "CUBE")) }
                .getOrDefault(ShapeType.CUBE)
            SceneObject(
                id = j.optString("id", "obj_$i"),
                name = j.optString("name", type.name),
                shapeType = type,
                position = Vec3(
                    j.optDouble("x", 0.0).toFloat(),
                    j.optDouble("y", 2.0).toFloat(),
                    j.optDouble("z", 0.0).toFloat()
                ),
                scale = Vec3(
                    j.optDouble("sx", 1.0).toFloat(),
                    j.optDouble("sy", 1.0).toFloat(),
                    j.optDouble("sz", 1.0).toFloat()
                ),
                mass = j.optDouble("mass", 5.0).toFloat(),
                mesh = MeshGenerator.generate(meshTypeFor(type), 2)
            )
        }
    }

    fun delete(ctx: Context, id: String) {
        File(dir(ctx), "$id.json").delete()
    }
}
