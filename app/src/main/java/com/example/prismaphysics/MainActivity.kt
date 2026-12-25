package com.example.prismaphysics

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.opengl.GLSurfaceView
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
import kotlin.math.sin

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: FrameLayout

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
    private lateinit var activeCamera: CameraObject
    private val cameras = mutableListOf<CameraObject>()

    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var activeAxis = 0 // 0=none, 1=X, 2=Y, 3=Z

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
            val obj = SceneObject(
                id = UUID.randomUUID().toString(),
                name = "${type.name} ${idx + 1}",
                shapeType = type,
                position = Vec3((idx - chosen.size / 2f) * 1.4f, 2.5f + idx * 0.4f, 0f),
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

        val touchLayer = View(this).apply {
            setOnTouchListener { _, event -> handleViewportTouch(event) }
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
        fun addToolBtn(label: String, onClick: () -> Unit) {
            leftBar.addView(Button(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.TRANSPARENT)
                setOnClickListener { onClick() }
            })
        }
        addToolBtn("Move") { gizmoMode = GizmoMode.MOVE }
        addToolBtn("Rotate") { gizmoMode = GizmoMode.ROTATE }
        addToolBtn("Scale") { gizmoMode = GizmoMode.SCALE }
        addToolBtn("Copy") { duplicateSelected() }
        addToolBtn("Grav") { showGravityDialog() }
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
            (camDist * cos(radPitch) * sin(radYaw)).toFloat(),
            (camDist * sin(radPitch)).toFloat().coerceAtLeast(-1.2f),
            (camDist * cos(radPitch) * cos(radYaw)).toFloat()
        )
        activeCamera.rotation = Vec3(-camPitch, -camYaw, 0f)
    }

    private fun handleViewportTouch(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x
                lastTouchY = event.y
                activeAxis = 0
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastTouchX
                val dy = event.y - lastTouchY
                if (event.pointerCount >= 2) {
                    camDist = (camDist + dy * 0.03f).coerceIn(3.5f, 24f)
                } else {
                    camYaw += dx * 0.35f
                    camPitch = (camPitch + dy * 0.35f).coerceIn(-75f, 75f)
                }
                lastTouchX = event.x
                lastTouchY = event.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> activeAxis = 0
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
        for (obj in objects) {
            val init = initialPositions[obj.id] ?: Vec3(0f, 2.5f, 0f)
            obj.position = init.copyOf()
            obj.linearVelocity = Vec3()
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
