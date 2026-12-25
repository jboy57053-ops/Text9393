package com.example.prismaphysics

import kotlin.math.abs

enum class BodySimMode { OFF, MOTION, STATIC }

class PhysicsEngine(
    var gravityEnabled: Boolean = true,
    var gravityY: Float = -9.8f,
    var floorY: Float = -2.0f,
    var restitution: Float = 0.25f,
    var friction: Float = 0.90f
) {
    fun step(
        dt: Float,
        objects: List<SceneObject>,
        modes: Map<String, BodySimMode>,
        draggedId: String? = null
    ) {
        val h = dt.coerceIn(0f, 0.05f)
        if (h == 0f) return

        for (obj in objects) {
            val mode = modes[obj.id] ?: BodySimMode.MOTION
            if (mode != BodySimMode.MOTION || obj.id == draggedId) continue

            if (gravityEnabled) {
                obj.linearVelocity.y += gravityY * h
            }
            obj.position.x += obj.linearVelocity.x * h
            obj.position.y += obj.linearVelocity.y * h
            obj.position.z += obj.linearVelocity.z * h

            val halfH = 0.5f * obj.scale.y
            val minY = floorY + halfH
            if (obj.position.y < minY) {
                obj.position.y = minY
                if (obj.linearVelocity.y < 0f) {
                    obj.linearVelocity.y = -obj.linearVelocity.y * restitution
                    if (abs(obj.linearVelocity.y) < 0.15f) obj.linearVelocity.y = 0f
                }
                obj.linearVelocity.x *= friction
                obj.linearVelocity.z *= friction
            }
        }

        for (i in objects.indices) {
            for (j in i + 1 until objects.size) {
                val a = objects[i]
                val b = objects[j]
                val modeA = modes[a.id] ?: BodySimMode.MOTION
                val modeB = modes[b.id] ?: BodySimMode.MOTION
                if (modeA == BodySimMode.OFF && modeB == BodySimMode.OFF) continue
                resolvePair(a, b, modeA, modeB, draggedId)
            }
        }
    }

    private fun resolvePair(
        a: SceneObject,
        b: SceneObject,
        modeA: BodySimMode,
        modeB: BodySimMode,
        draggedId: String?
    ) {
        val dx = b.position.x - a.position.x
        val dy = b.position.y - a.position.y
        val dz = b.position.z - a.position.z

        val ox = (0.5f * (a.scale.x + b.scale.x)) - abs(dx)
        val oy = (0.5f * (a.scale.y + b.scale.y)) - abs(dy)
        val oz = (0.5f * (a.scale.z + b.scale.z)) - abs(dz)
        if (ox <= 0f || oy <= 0f || oz <= 0f) return

        val lockA = modeA == BodySimMode.STATIC || a.id == draggedId
        val lockB = modeB == BodySimMode.STATIC || b.id == draggedId
        if (lockA && lockB) return

        val shareA = if (lockA) 0f else if (lockB) 1f else 0.5f
        val shareB = 1f - shareA

        when {
            oy <= ox && oy <= oz -> {
                val s = if (dy >= 0f) 1f else -1f
                a.position.y -= s * oy * shareA
                b.position.y += s * oy * shareB
                if (!lockA) a.linearVelocity.y = 0f
                if (!lockB) b.linearVelocity.y = 0f
            }
            ox <= oz -> {
                val s = if (dx >= 0f) 1f else -1f
                a.position.x -= s * ox * shareA
                b.position.x += s * ox * shareB
                if (!lockA) a.linearVelocity.x = 0f
                if (!lockB) b.linearVelocity.x = 0f
            }
            else -> {
                val s = if (dz >= 0f) 1f else -1f
                a.position.z -= s * oz * shareA
                b.position.z += s * oz * shareB
                if (!lockA) a.linearVelocity.z = 0f
                if (!lockB) b.linearVelocity.z = 0f
            }
        }
    }
}
