package com.example.prismaphysics

import kotlin.math.abs
import kotlin.math.max

class PhysicsEngine(
    var gravityY: Float = -9.81f,
    var floorY: Float = 0f,
    var restitution: Float = 0.25f,
    var friction: Float = 0.88f
) {
    fun step(
        dt: Float,
        bodies: List<PhysicsBody>,
        draggedBodyId: String? = null
    ) {
        val clampedDt = dt.coerceIn(0f, 0.05f)
        if (clampedDt == 0f) return

        // 1. Integrate non-static, non-dragged bodies
        for (b in bodies) {
            if (b.isStatic || b.id == draggedBodyId) continue
            b.vy += gravityY * clampedDt
            b.x += b.vx * clampedDt
            b.y += b.vy * clampedDt
            b.z += b.vz * clampedDt
        }

        // 2. Rigid floor collision (never falls)
        for (b in bodies) {
            if (b.isStatic) continue
            val minY = floorY + b.halfHeight
            if (b.y < minY) {
                b.y = minY
                if (b.vy < 0f) {
                    b.vy = -b.vy * restitution
                    if (abs(b.vy) < 0.15f) b.vy = 0f
                }
                b.vx *= friction
                b.vz *= friction
            }
        }

        // 3. Object-to-object AABB separation
        for (i in bodies.indices) {
            for (j in i + 1 until bodies.size) {
                val a = bodies[i]
                val b = bodies[j]
                if (a.isStatic && b.isStatic) continue
                resolveBoxPair(a, b, draggedBodyId)
            }
        }
    }

    private fun resolveBoxPair(
        a: PhysicsBody,
        b: PhysicsBody,
        draggedBodyId: String?
    ) {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val dz = b.z - a.z

        val overlapX = (a.halfWidth + b.halfWidth) - abs(dx)
        val overlapY = (a.halfHeight + b.halfHeight) - abs(dy)
        val overlapZ = (a.halfDepth + b.halfDepth) - abs(dz)

        if (overlapX <= 0f || overlapY <= 0f || overlapZ <= 0f) return

        val aLocked = a.isStatic || a.id == draggedBodyId
        val bLocked = b.isStatic || b.id == draggedBodyId
        if (aLocked && bLocked) return

        val shareA = if (aLocked) 0f else if (bLocked) 1f else 0.5f
        val shareB = 1f - shareA

        when {
            overlapY <= overlapX && overlapY <= overlapZ -> {
                val sign = if (dy >= 0f) 1f else -1f
                a.y -= sign * overlapY * shareA
                b.y += sign * overlapY * shareB
                if (!aLocked) a.vy = 0f
                if (!bLocked) b.vy = 0f
            }
            overlapX <= overlapZ -> {
                val sign = if (dx >= 0f) 1f else -1f
                a.x -= sign * overlapX * shareA
                b.x += sign * overlapX * shareB
                if (!aLocked) a.vx = 0f
                if (!bLocked) b.vx = 0f
            }
            else -> {
                val sign = if (dz >= 0f) 1f else -1f
                a.z -= sign * overlapZ * shareA
                b.z += sign * overlapZ * shareB
                if (!aLocked) a.vz = 0f
                if (!bLocked) b.vz = 0f
            }
        }
    }
}

data class PhysicsBody(
    val id: String,
    var x: Float,
    var y: Float,
    var z: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    val halfWidth: Float = 0.5f,
    val halfHeight: Float = 0.5f,
    val halfDepth: Float = 0.5f,
    val isStatic: Boolean = false
)
