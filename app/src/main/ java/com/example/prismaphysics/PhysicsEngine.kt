package com.example.prismaphysics

import kotlin.math.max
import kotlin.math.sqrt

class PhysicsEngine {
    var gravityEnabled: Boolean = true
    var gravity: Float = -9.81f
    var fixedDt: Float = 1f / 60f     // Selector: 1/60, 1/120, 1/240
    var substeps: Int = 4             // Selector: 1, 2, 4, 8
    var timeScale: Float = 1.0f       // Slow-mo slider (e.g. 0.1f -> 2.0f)

    fun launch(objects: List<SceneObject>) {
        for (obj in objects) {
            val dir = obj.velocityArrowDir.normalized()
            obj.linearVelocity = dir * obj.initialSpeed
        }
    }

    fun reset(objects: List<SceneObject>) {
        for (obj in objects) {
            obj.mesh.baseVertices.copyInto(obj.mesh.currentVertices)
            obj.mesh.velocities.fill(0f)
            obj.linearVelocity = Vec3()
        }
    }

    fun step(objects: List<SceneObject>, groundY: Float = -2.0f) {
        val dt = (fixedDt * timeScale) / substeps.coerceAtLeast(1)
        repeat(substeps.coerceAtLeast(1)) {
            for (obj in objects) {
                if (gravityEnabled) obj.linearVelocity.y += gravity * dt
                obj.position.x += obj.linearVelocity.x * dt
                obj.position.y += obj.linearVelocity.y * dt
                obj.position.z += obj.linearVelocity.z * dt

                when (obj.material.type) {
                    MaterialType.CLOTH -> stepCloth(obj, dt, groundY)
                    MaterialType.METAL -> stepMetalGroundCheck(obj, groundY)
                    MaterialType.RIGID -> if (obj.position.y - obj.scale.y * 0.5f < groundY) {
                        obj.position.y = groundY + obj.scale.y * 0.5f
                        obj.linearVelocity.y *= -0.35f
                    }
                }
            }
            resolveObjectCollisions(objects)
        }
    }

    private fun stepCloth(obj: SceneObject, dt: Float, groundY: Float) {
        val v = obj.mesh.currentVertices
        val vel = obj.mesh.velocities
        // 1. Apply gravity to vertices in local-relative space
        for (i in v.indices step 3) {
            if (gravityEnabled) vel[i + 1] += gravity * 0.15f * dt
            v[i] += vel[i] * dt
            v[i + 1] += vel[i + 1] * dt
            v[i + 2] += vel[i + 2] * dt
            vel[i] *= 0.985f; vel[i + 1] *= 0.985f; vel[i + 2] *= 0.985f

            // Ground clamp
            val worldY = obj.position.y + v[i + 1] * obj.scale.y
            if (worldY < groundY) {
                v[i + 1] = (groundY - obj.position.y) / max(0.01f, obj.scale.y)
                vel[i + 1] *= -0.1f
            }
        }
        // 2. XPBD distance constraints (keeps shape identity while draping/folding)
        val stiffness = 0.65f
        for (e in obj.mesh.edges.indices) {
            val (a, b) = obj.mesh.edges[e]
            val ia = a * 3; val ib = b * 3
            val dx = v[ib] - v[ia]; val dy = v[ib + 1] - v[ia + 1]; val dz = v[ib + 2] - v[ia + 2]
            val dist = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f)
            val diff = (dist - obj.mesh.restLengths[e]) / dist * 0.5f * stiffness
            v[ia] += dx * diff; v[ia + 1] += dy * diff; v[ia + 2] += dz * diff
            v[ib] -= dx * diff; v[ib + 1] -= dy * diff; v[ib + 2] -= dz * diff
        }
    }

    private fun stepMetalGroundCheck(obj: SceneObject, groundY: Float) {
        val v = obj.mesh.currentVertices
        val yield = (1f - obj.material.metalStructuralIntegrity).coerceIn(0.05f, 1f)
        for (i in v.indices step 3) {
            val wy = obj.position.y + v[i + 1] * obj.scale.y
            if (wy < groundY) {
                val pen = (groundY - wy) / max(0.01f, obj.scale.y)
                // Permanent plastic denting based on integrity
                v[i + 1] += pen * yield
                obj.linearVelocity.y *= -0.12f
            }
        }
    }

    private fun resolveObjectCollisions(objects: List<SceneObject>) {
        for (i in 0 until objects.size) {
            for (j in i + 1 until objects.size) {
                val a = objects[i]; val b = objects[j]
                val delta = b.position - a.position
                val dist = delta.length()
                val minDist = (a.scale.x + b.scale.x) * 0.5f
                if (dist > 0.0001f && dist < minDist) {
                    val n = delta.normalized()
                    val overlap = minDist - dist
                    val invMa = 1f / max(0.1f, a.mass)
                    val invMb = 1f / max(0.1f, b.mass)
                    val sumInv = invMa + invMb
                    a.position = a.position - n * (overlap * (invMa / sumInv))
                    b.position = b.position + n * (overlap * (invMb / sumInv))

                    val relVel = b.linearVelocity - a.linearVelocity
                    val vn = relVel.x * n.x + relVel.y * n.y + relVel.z * n.z
                    if (vn < 0f) {
                        val impulse = -(1.2f * vn) / sumInv
                        a.linearVelocity = a.linearVelocity - n * (impulse * invMa)
                        b.linearVelocity = b.linearVelocity + n * (impulse * invMb)
                        // Plastic metal bending on impact
                        val impactForce = -vn * (a.mass + b.mass) * 0.02f
                        if (a.material.type == MaterialType.METAL) dentMesh(a, b.position, impactForce)
                        if (b.material.type == MaterialType.METAL) dentMesh(b, a.position, impactForce)
                    }
                }
            }
        }
    }

    private fun dentMesh(target: SceneObject, hitWorld: Vec3, impactForce: Float) {
        val threshold = target.material.metalStructuralIntegrity * 2.0f
        if (impactForce < threshold) return
        val v = target.mesh.currentVertices
        val dentAmount = (impactForce - threshold) * 0.12f
        val localHit = hitWorld - target.position
        for (i in v.indices step 3) {
            val dx = v[i] - localHit.x
            val dy = v[i + 1] - localHit.y
            val dz = v[i + 2] - localHit.z
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < 1.2f) {
                val falloff = 1f - d / 1.2f
                val push = dentAmount * falloff
                val nx = dx / d.coerceAtLeast(1e-4f)
                val ny = dy / d.coerceAtLeast(1e-4f)
                val nz = dz / d.coerceAtLeast(1e-4f)
                v[i] += nx * push
                v[i + 1] += ny * push
                v[i + 2] += nz * push
            }
        }
    }
}
