package com.example.prismaphysics

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.util.UUID
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: FrameLayout
    private var gizmoOverlay: GizmoOverlayView? = null
    private val toolButtons = mutableMapOf<GizmoMode, Button>()

    private val physics = PhysicsEngine()
    private val objects = mutableListOf<SceneObject>()
    private val groups = mutableListOf<SceneGroup>()
    private val bodyModes = mutableMapOf<String, BodySimMode>()
    private val initialPositions = mutableMapOf<String, Vec3>()

    private var activeSimId: String = UUID.randomUUID().toString()
    private var activeSimName: String = "Simulation"
    private var selectedId: String? = null
    private var gizmoMode: GizmoMode = GizmoMode.MOVE
    private var isPaused: Boolean = false
    private var lastFrameMs: Long = 0L

    private var camYaw = 35f
    private var camPitch = 22f
    private var camDist = 9.5f
    private val camTarget = Vec3(0f, 0.5f, 0f)
    private lateinit var activeCamera: CameraObject
    private val cameras = mutableListOf<CameraObject>()

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var lastPinchDist = 0f
    private var activeAxis = 0 // 0=none, 1=X, 2=Y, 3=Z
    private var downX = 0f
    private var downY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activeCamera = CameraObject(id = "cam_main", name = "Main Camera")
        cameras.add(activeCamera)

        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#121214"))
        }
        setContentView(rootLayout)
        showMainMenu()
    }

    private fun showMainMenu() {
        rootLayout.removeAllViews()
        gizmoOverlay = null
        toolButtons.clear()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 36, 36, 36)
        }

        val createBtn = Button(this).apply {
            text = "+  Create new simulation"
            setTextColor(Color.WHITE)
            textSize = 15f
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#3B82F6"))
                cornerRadius = 18f
            }
            setPadding(48, 24, 48, 24)
            setOnClickListener { showInitialMenu() }
        }
        container.addView(
            createBtn,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = 32
            }
        )

        container.addView(TextView(this).apply {
            text = "Simulations"
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(0, 0, 0, 14)
        })

        val listScroll = ScrollView(this)
        val listCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val saved = SimulationStorage.list(this)

        if (saved.isEmpty()) {
            listCol.addView(TextView(this).apply {
                text = "No saved simulations yet"
                setTextColor(Color.parseColor("#7A7F88"))
                textSize = 14f
            })
        } else {
            for (item in saved) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(24, 18, 16, 18)
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#1D1F24"))
                        cornerRadius = 16f
                    }
                }
                val title = TextView(this).apply {
                    text = "${item.name}  (${item.shapeCount})"
                    setTextColor(Color.WHITE)
                    textSize = 15f
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener { openSavedSimulation(item) }
                }
                val trash = ImageButton(this).apply {
                    setImageResource(android.R.drawable.ic_menu_delete)
                    setBackgroundColor(Color.TRANSPARENT)
                    setColorFilter(Color.parseColor("#EF4444"))
                    setOnClickListener {
                        SimulationStorage.delete(this@MainActivity, item.id)
                        showMainMenu()
                    }
                }
                row.addView(title)
                row.addView(trash)
                listCol.addView(
                    row,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 12 }
                )
            }
        }
        listScroll.addView(listCol)
        container.addView(listScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        rootLayout.addView(container)
    }

    private fun openSavedSimulation(item: SavedSimSummary) {
        objects.clear()
        bodyModes.clear()
        initialPositions.clear()
        val loaded = SimulationStorage.loadObjects(this, item.id)
        loaded.forEach { obj ->
            objects.add(obj)
            bodyModes[obj.id] = BodySimMode.MOTION
            initialPositions[obj.id] = obj.position.copyOf()
        }
        activeSimId = item.id
        activeSimName = item.name
        selectedId = objects.firstOrNull()?.id
        showSimulationScreen()
    }

    private fun showInitialMenu() {
        rootLayout.removeAllViews()
        gizmoOverlay = null
        toolButtons.clear()

        val selected = mutableListOf<ShapeType>()
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#141416"))
            setPadding(32, 28, 32, 28)
        }

        val header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val titleTv = TextView(this).apply {
            text = "Choose shapes to start with"
            setTextColor(Color.WHITE)
            textSize = 20f
        }
        val countTv = TextView(this).apply {
            text = "0/6"
            setTextColor(Color.parseColor("#B8BCC4"))
            textSize = 18f
            setPadding(0, 8, 0, 0)
        }
        header.addView(titleTv)
        header.addView(countTv)
        root.addView(
            header,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            )
        )

        val createBtn = Button(this).apply {
            text = "Create"
            visibility = View.GONE
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#3B82F6"))
                cornerRadius = 16f
            }
            setPadding(44, 18, 44, 18)
            setOnClickListener { startNewSimulation(selected) }
        }
        root.addView(
            createBtn,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
        )

        val bottomSection = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bottomSection.addView(TextView(this).apply {
            text = "Shapes"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, 0, 0, 10)
        })

        val shapes = listOf(
            ShapeType.CUBE to "Cube",
            ShapeType.SPHERE to "Sphere",
            ShapeType.CYLINDER to "Cylinder",
            ShapeType.THIN_PLANE to "Plane",
            ShapeType.PYRAMID to "Pyramid",
            ShapeType.TORUS to "Torus"
        )

        val scroll = HorizontalScrollView(this)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        for ((type, label) in shapes) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(28, 22, 28, 22)
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#222429"))
                    cornerRadius = 14f
                }
            }
            val icon = TextView(this).apply {
                text = when (type) {
                    ShapeType.CUBE -> "▣"
                    ShapeType.SPHERE -> "◯"
                    ShapeType.CYLINDER -> "⬭"
                    ShapeType.THIN_PLANE -> "◪"
                    ShapeType.PYRAMID -> "▲"
                    else -> "◎"
                }
                setTextColor(Color.WHITE)
                textSize = 24f
                gravity = Gravity.CENTER
            }
            val nameTv = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 13f
                setPadding(0, 10, 0, 0)
            }
            card.addView(icon)
            card.addView(nameTv)

            card.setOnClickListener {
                if (selected.contains(type)) {
                    selected.remove(type)
                    (card.background as GradientDrawable).setColor(Color.parseColor("#222429"))
                } else if (selected.size < 6) {
                    selected.add(type)
                    (card.background as GradientDrawable).setColor(Color.parseColor("#2563EB"))
                }
                countTv.text = "${selected.size}/6"
                createBtn.visibility = if (selected.isNotEmpty()) View.VISIBLE else View.GONE
            }

            row.addView(
                card,
                LinearLayout.LayoutParams(210, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = 14 }
            )
        }

        scroll.addView(row)
        bottomSection.addView(scroll)
        root.addView(
            bottomSection,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            )
        )
        rootLayout.addView(root)
    }

    private fun startNewSimulation(chosen: List<ShapeType>) {
        objects.clear()
        bodyModes.clear()
        initialPositions.clear()

        chosen.forEachIndexed { idx, type ->
            val dir = if (idx % 2 == 0) 1f else -1f
            val obj = SceneObject(
                id = UUID.randomUUID().toString(),
                name = "${type.name} ${idx + 1}",
                shapeType = type,
                position = Vec3((idx - chosen.size / 2f) * 1.4f, 2.5f + idx * 0.4f, 0f),
                initialSpeed = 2.0f,
                linearVelocity = Vec3(dir * 1.5f, 0.5f, 0f),
                mesh = MeshGenerator.generate(SimulationStorage.meshTypeFor(type), 2)
            )
            objects.add(obj)
            bodyModes[obj.id] = BodySimMode.MOTION
            initialPositions[obj.id] = obj.position.copyOf()
        }

        activeSimId = UUID.randomUUID().toString()
        activeSimName = "Sim ${SimulationStorage.list(this).size + 1}"
        selectedId = objects.firstOrNull()?.id
        SimulationStorage.save(this, activeSimId, activeSimName, objects)
        showSimulationScreen()
    }

    private fun showSimulationScreen() {
        rootLayout.removeAllViews()
        toolButtons.clear()
        lastFrameMs = System.currentTimeMillis()

        val glView = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            setRenderer(
                GLRenderer(
                    getObjects = { objects.toList() },
                    getGroups = { groups.toList() },
                    getCameras = { cameras.toList() },
                    getActiveCameraId = { activeCamera.id },
                    getSelectedObjectId = { selectedId },
                    onTick = { tickPhysics() }
                )
            )
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
        rootLayout.addView(
            glView,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val overlay = GizmoOverlayView(this) {
            objects.firstOrNull { it.id == selectedId }
        }.also { gizmoOverlay = it }
        rootLayout.addView(
            overlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val touchLayer = View(this).apply {
            setOnTouchListener { _, event -> handleViewportTouch(event, this) }
        }
        rootLayout.addView(
            touchLayer,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        )

        val leftBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#CC181A1F"))
            setPadding(12, 18, 12, 18)
        }
        fun addModeBtn(mode: GizmoMode, label: String) {
            val btn = Button(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.WHITE)
                setOnClickListener {
                    gizmoMode = mode
                    refreshToolButtons()
                }
            }
            toolButtons[mode] = btn
            leftBar.addView(btn)
        }
        addModeBtn(GizmoMode.MOVE, "Move")
        addModeBtn(GizmoMode.ROTATE, "Rotate")
        addModeBtn(GizmoMode.SCALE, "Scale")
        refreshToolButtons()

        fun addActionBtn(label: String, onClick: () -> Unit) {
            leftBar.addView(Button(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener { onClick() }
            })
        }
        addActionBtn("Copy") { duplicateSelected() }
        addActionBtn("Grav") { showGravityDialog() }
        rootLayout.addView(
            leftBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.START or Gravity.CENTER_VERTICAL
            )
        )

        val rightControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(0, 24, 24, 0)
        }
        val pauseBtn = Button(this).apply {
            text = if (isPaused) "▶" else "❚❚"
            textSize = 16f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC262930"))
            }
            setOnClickListener {
                isPaused = !isPaused
                text = if (isPaused) "▶" else "❚❚"
            }
        }
        val resetBtn = Button(this).apply {
            text = "↺"
            textSize = 16f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC262930"))
            }
            setOnClickListener { resetSimulation() }
        }
        rightControls.addView(pauseBtn, LinearLayout.LayoutParams(112, 112).apply { bottomMargin = 14 })
        rightControls.addView(resetBtn, LinearLayout.LayoutParams(112, 112))
        rootLayout.addView(
            rightControls,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            )
        )

        val modeBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#DD181A1F"))
            setPadding(16, 10, 16, 10)
        }
        for (mode in BodySimMode.entries) {
            modeBar.addView(Button(this).apply {
                text = mode.name.lowercase().replaceFirstChar { it.uppercase() }
                textSize = 12f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener {
                    selectedId?.let { id -> bodyModes[id] = mode }
                }
            })
        }
        rootLayout.addView(
            modeBar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply { bottomMargin = 18 }
        )
    }

    private fun refreshToolButtons() {
        for ((mode, btn) in toolButtons) {
            btn.setBackgroundColor(
                if (mode == gizmoMode) Color.parseColor("#2563EB") else Color.TRANSPARENT
            )
        }
    }

    private fun tickPhysics() {
        val now = System.currentTimeMillis()
        val dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
        lastFrameMs = now

        if (!isPaused) {
            val dragged = if (activeAxis != 0) selectedId else null
            physics.step(dt, objects, bodyModes, dragged)
        }

        val radYaw = Math.toRadians(camYaw.toDouble())
        val radPitch = Math.toRadians(camPitch.toDouble())
        activeCamera.position = Vec3(
            camTarget.x + (camDist * cos(radPitch) * sin(radYaw)).toFloat(),
            (camTarget.y + (camDist * sin(radPitch)).toFloat()).coerceAtLeast(-1.2f),
            camTarget.z + (camDist * cos(radPitch) * cos(radYaw)).toFloat()
        )
        activeCamera.rotation = Vec3(-camPitch, -camYaw, 0f)

        runOnUiThread { updateGizmoScreenCoords() }
    }

    private fun buildViewProj(width: Int, height: Int): FloatArray {
        val view = FloatArray(16)
        val proj = FloatArray(16)
        val vp = FloatArray(16)
        Matrix.setLookAtM(
            view, 0,
            activeCamera.position.x, activeCamera.position.y, activeCamera.position.z,
            camTarget.x, camTarget.y, camTarget.z,
            0f, 1f, 0f
        )
        val aspect = if (height > 0) width.toFloat() / height else 1f
        Matrix.perspectiveM(proj, 0, activeCamera.fov, aspect, 0.1f, 100f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)
        return vp
    }

    private fun projectToScreen(pos: Vec3, vp: FloatArray, width: Int, height: Int): Pair<Float, Float>? {
        val clip = FloatArray(4)
        Matrix.multiplyMV(clip, 0, vp, 0, floatArrayOf(pos.x, pos.y, pos.z, 1f), 0)
        if (clip[3] <= 0.01f) return null
        val ndcX = clip[0] / clip[3]
        val ndcY = clip[1] / clip[3]
        return ((ndcX * 0.5f + 0.5f) * width) to ((1f - (ndcY * 0.5f + 0.5f)) * height)
    }

    private fun updateGizmoScreenCoords() {
        val overlay = gizmoOverlay ?: return
        val w = overlay.width
        val h = overlay.height
        val selected = objects.firstOrNull { it.id == selectedId }
        if (w == 0 || h == 0 || selected == null) {
            overlay.setGizmo(null, null, null, null, gizmoMode, activeAxis)
            return
        }
        val vp = buildViewProj(w, h)
        val origin = projectToScreen(selected.position, vp, w, h)
        val len = 1.25f
        val ax = projectToScreen(Vec3(selected.position.x + len, selected.position.y, selected.position.z), vp, w, h)
        val ay = projectToScreen(Vec3(selected.position.x, selected.position.y + len, selected.position.z), vp, w, h)
        val az = projectToScreen(Vec3(selected.position.x, selected.position.y, selected.position.z + len), vp, w, h)
        overlay.setGizmo(origin, ax, ay, az, gizmoMode, activeAxis)
    }

    private fun hitTestAxis(x: Float, y: Float): Int {
        val overlay = gizmoOverlay ?: return 0
        val axes = listOf(1 to overlay.axisX, 2 to overlay.axisY, 3 to overlay.axisZ)
        val origin = overlay.origin ?: return 0
        var bestAxis = 0
        var bestDist = 72f // touch radius in px
        for ((axisId, tip) in axes) {
            if (tip == null) continue
            val d = pointToSegmentDist(x, y, origin.first, origin.second, tip.first, tip.second)
            if (d < bestDist) {
                bestDist = d
                bestAxis = axisId
            }
        }
        return bestAxis
    }

    private fun pointToSegmentDist(
        px: Float, py: Float,
        x1: Float, y1: Float,
        x2: Float, y2: Float
    ): Float {
        val vx = x2 - x1
        val vy = y2 - y1
        val lenSq = vx * vx + vy * vy
        if (lenSq < 1e-4f) return hypot(px - x1, py - y1)
        val t = (((px - x1) * vx + (py - y1) * vy) / lenSq).coerceIn(0f, 1f)
        return hypot(px - (x1 + t * vx), py - (y1 + t * vy))
    }

    private fun pickObjectAt(x: Float, y: Float, width: Int, height: Int): String? {
        val vp = buildViewProj(width, height)
        var bestId: String? = null
        var bestDist = 96f
        for (obj in objects) {
            val pt = projectToScreen(obj.position, vp, width, height) ?: continue
            val d = hypot(x - pt.first, y - pt.second)
            if (d < bestDist) {
                bestDist = d
                bestId = obj.id
            }
        }
        return bestId
    }

    private fun applyGizmoDelta(obj: SceneObject, dx: Float, dy: Float) {
        val delta = (dx - dy) * 0.015f
        when (gizmoMode) {
            GizmoMode.MOVE -> {
                obj.linearVelocity = Vec3()
                when (activeAxis) {
                    1 -> obj.position.x += delta * 2.2f
                    2 -> obj.position.y += -dy * 0.022f
                    3 -> obj.position.z += delta * 2.2f
                }
            }
            GizmoMode.ROTATE -> {
                val rotDelta = (dx - dy) * 0.8f
                when (activeAxis) {
                    1 -> obj.rotation.x += rotDelta
                    2 -> obj.rotation.y += rotDelta
                    3 -> obj.rotation.z += rotDelta
                }
            }
            GizmoMode.SCALE -> {
                val scaleDelta = (dx - dy) * 0.012f
                when (activeAxis) {
                    1 -> obj.scale.x = (obj.scale.x + scaleDelta).coerceIn(0.25f, 4f)
                    2 -> obj.scale.y = (obj.scale.y + scaleDelta).coerceIn(0.25f, 4f)
                    3 -> obj.scale.z = (obj.scale.z + scaleDelta).coerceIn(0.25f, 4f)
                }
            }
        }
    }

    private fun handleViewportTouch(event: MotionEvent, view: View): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
                downX = event.x
                downY = event.y
                activeAxis = hitTestAxis(event.x, event.y)
                lastPinchDist = 0f
                updateGizmoScreenCoords()
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) {
                    activeAxis = 0
                    lastPinchDist = hypot(
                        event.getX(1) - event.getX(0),
                        event.getY(1) - event.getY(0)
                    )
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val dist = hypot(
                        event.getX(1) - event.getX(0),
                        event.getY(1) - event.getY(0)
                    )
                    if (lastPinchDist > 1f) {
                        val ratio = lastPinchDist / dist
                        camDist = (camDist * ratio).coerceIn(3.5f, 24f)
                    }
                    lastPinchDist = dist
                    return true
                }

                val dx = event.x - lastTouchX
                val dy = event.y - lastTouchY

                val selected = objects.firstOrNull { it.id == selectedId }
                if (activeAxis != 0 && selected != null) {
                    applyGizmoDelta(selected, dx, dy)
                    updateGizmoScreenCoords()
                } else {
                    camYaw += dx * 0.35f
                    camPitch = (camPitch - dy * 0.35f).coerceIn(-75f, 75f)
                }
                lastTouchX = event.x
                lastTouchY = event.y
            }
            MotionEvent.ACTION_UP -> {
                val moved = hypot(event.x - downX, event.y - downY)
                if (activeAxis == 0 && moved < 24f) {
                    val picked = pickObjectAt(event.x, event.y, view.width, view.height)
                    if (picked != null) {
                        selectedId = picked
                        updateGizmoScreenCoords()
                    }
                }
                if (activeAxis != 0) {
                    SimulationStorage.save(this, activeSimId, activeSimName, objects)
                }
                activeAxis = 0
                lastPinchDist = 0f
                updateGizmoScreenCoords()
            }
            MotionEvent.ACTION_CANCEL -> {
                activeAxis = 0
                lastPinchDist = 0f
                updateGizmoScreenCoords()
            }
        }
        return true
    }

    private fun duplicateSelected() {
        val src = objects.firstOrNull { it.id == selectedId } ?: return
        val copy = src.copy(
            id = UUID.randomUUID().toString(),
            name = "${src.name} Copy",
            position = Vec3(src.position.x + 0.6f, src.position.y + 0.6f, src.position.z),
            linearVelocity = Vec3()
        )
        objects.add(copy)
        bodyModes[copy.id] = bodyModes[src.id] ?: BodySimMode.MOTION
        initialPositions[copy.id] = copy.position.copyOf()
        selectedId = copy.id
        SimulationStorage.save(this, activeSimId, activeSimName, objects)
    }

    private fun resetSimulation() {
        for ((idx, obj) in objects.withIndex()) {
            val init = initialPositions[obj.id] ?: Vec3(0f, 2.5f, 0f)
            obj.position = init.copyOf()
            val dir = if (idx % 2 == 0) 1f else -1f
            obj.linearVelocity = Vec3(dir * obj.initialSpeed.coerceAtLeast(1.5f), 0.5f, 0f)
            obj.rotation = Vec3()
        }
    }

    private fun showGravityDialog() {
        val input = EditText(this).apply {
            setText((-physics.gravityY).toString())
        }
        AlertDialog.Builder(this)
            .setTitle("Gravity Control (m/s²)")
            .setView(input)
            .setPositiveButton("Apply") { _, _ ->
                val v = input.text.toString().toFloatOrNull() ?: 9.8f
                physics.gravityY = -kotlin.math.abs(v)
                physics.gravityEnabled = true
            }
            .setNeutralButton(if (physics.gravityEnabled) "Turn Off" else "Turn On") { _, _ ->
                physics.gravityEnabled = !physics.gravityEnabled
            }
            .show()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (objects.isNotEmpty() && rootLayout.childCount > 1) {
            SimulationStorage.save(this, activeSimId, activeSimName, objects)
            showMainMenu()
        } else {
            super.onBackPressed()
        }
    }
}

private class GizmoOverlayView(
    context: android.content.Context,
    private val selectedProvider: () -> SceneObject?
) : View(context) {

    var origin: Pair<Float, Float>? = null
        private set
    var axisX: Pair<Float, Float>? = null
        private set
    var axisY: Pair<Float, Float>? = null
        private set
    var axisZ: Pair<Float, Float>? = null
        private set

    private var mode: GizmoMode = GizmoMode.MOVE
    private var activeAxis: Int = 0

    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 7f
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
    private val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 28f
        isFakeBoldText = true
    }

    fun setGizmo(
        origin: Pair<Float, Float>?,
        x: Pair<Float, Float>?,
        y: Pair<Float, Float>?,
        z: Pair<Float, Float>?,
        mode: GizmoMode,
        activeAxis: Int
    ) {
        this.origin = origin
        axisX = x
        axisY = y
        axisZ = z
        this.mode = mode
        this.activeAxis = activeAxis
        invalidate()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        val o = origin ?: return
        val sel = selectedProvider() ?: return

        drawAxis(canvas, o, axisX, 1, Color.parseColor("#EF4444"), "X")
        drawAxis(canvas, o, axisY, 2, Color.parseColor("#22C55E"), "Y")
        drawAxis(canvas, o, axisZ, 3, Color.parseColor("#3B82F6"), "Z")

        paint.style = android.graphics.Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawCircle(o.first, o.second, 10f, paint)

        labelPaint.color = Color.WHITE
        val tag = "${sel.name} [${mode.name}]"
        canvas.drawText(tag, o.first + 16f, o.second - 16f, labelPaint)
    }

    private fun drawAxis(
        canvas: android.graphics.Canvas,
        o: Pair<Float, Float>,
        tip: Pair<Float, Float>?,
        axisId: Int,
        color: Int,
        letter: String
    ) {
        val t = tip ?: return
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = if (activeAxis == axisId) 12f else 7f
        paint.color = color
        canvas.drawLine(o.first, o.second, t.first, t.second, paint)

        paint.style = android.graphics.Paint.Style.FILL
        when (mode) {
            GizmoMode.MOVE -> canvas.drawCircle(t.first, t.second, 14f, paint)
            GizmoMode.ROTATE -> canvas.drawCircle(t.first, t.second, 18f, paint.apply {
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 5f
            })
            GizmoMode.SCALE -> canvas.drawRect(t.first - 12f, t.second - 12f, t.first + 12f, t.second + 12f, paint)
        }
        labelPaint.color = color
        canvas.drawText(letter, t.first + 14f, t.second - 6f, labelPaint)
    }
}
