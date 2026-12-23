package com.example.prismaphysics

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.util.UUID

class MainActivity : AppCompatActivity() {

    private val objects = mutableListOf<SceneObject>()
    private val groups = mutableListOf<SceneGroup>()
    private val cameras = mutableListOf<CameraObject>()
    private val selectedIds = mutableSetOf<String>()

    private var activeCameraId: String = "cam_main"
    private var gizmoMode = GizmoMode.MOVE
    @Volatile private var isPlaying = false
    @Volatile private var isExporting = false

    private val physics = PhysicsEngine()
    private lateinit var glView: GLSurfaceView
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    private val importMeshLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            val name = contentResolver.query(uri, null, null, null, null)?.use { c ->
                val col = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (c.moveToFirst() && col >= 0) c.getString(col) else "ImportedMesh"
            } ?: "ImportedMesh"

            contentResolver.openInputStream(uri)?.use { stream ->
                val mesh = when {
                    name.endsWith(".glb", true) -> MeshGenerator.loadGlb(stream)
                    name.endsWith(".gltf", true) -> MeshGenerator.loadGltf(stream)
                    else -> MeshGenerator.loadObj(stream)
                }
                val obj = SceneObject(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    shapeType = ShapeType.CUSTOM,
                    position = Vec3(0f, 1.5f, 0f),
                    mesh = mesh
                )
                objects.add(obj)
                selectedIds.clear()
                selectedIds.add(obj.id)
                refreshCameraLinkSpinner()
                Toast.makeText(this, "Imported $name", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            showErrorDialog("Import Failed", e)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installCrashCatcher()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        cameras.add(CameraObject("cam_main", "Camera 1", Vec3(0f, 2.5f, 8f), Vec3(-15f, 0f, 0f)))
        addPreset(ShapeType.CUBE, "Cube 1")

        glView = findViewById(R.id.glSurfaceView)
        glView.setEGLContextClientVersion(3)
        glView.setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        val renderer = GLRenderer(
            getObjects = { objects },
            getGroups = { groups },
            getCameras = { cameras },
            getActiveCameraId = { activeCameraId },
            getSelectedObjectId = { selectedIds.lastOrNull() },
            onTick = {
                if (isPlaying && !isExporting) {
                    try {
                        physics.step(objects)
                    } catch (e: Exception) {
                        isPlaying = false
                        runOnUiThread { showErrorDialog("Physics Error", e) }
                    }
                }
            }
        )
        glView.setRenderer(renderer)
        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY

        setupControls()
        setupTouchOrbit()
        refreshCameraLinkSpinner()
        checkPreviousCrashLog()
    }

    override fun onResume() {
        super.onResume()
        if (::glView.isInitialized) glView.onResume()
    }

    override fun onPause() {
        if (::glView.isInitialized) glView.onPause()
        super.onPause()
    }

    private fun installCrashCatcher() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val trace = Log.getStackTraceString(throwable)
                File(filesDir, "last_crash.txt").writeText(trace)
            } catch (_: Exception) {
            }
            prev?.uncaughtException(thread, throwable)
        }
    }

    private fun checkPreviousCrashLog() {
        val file = File(filesDir, "last_crash.txt")
        if (file.exists()) {
            val trace = file.readText()
            file.delete()
            AlertDialog.Builder(this)
                .setTitle("Previous Crash Log")
                .setMessage(trace.take(2000))
                .setPositiveButton("Copy") { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Crash", trace))
                }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    private fun showErrorDialog(title: String, e: Throwable) {
        val trace = Log.getStackTraceString(e)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(trace.take(1500))
            .setPositiveButton("Copy") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Error", trace))
            }
            .setNegativeButton("OK", null)
            .show()
    }

    private fun setupControls() {
        val drawer = findViewById<ScrollView>(R.id.sideDrawer)
        findViewById<Button>(R.id.btnDrawer).setOnClickListener {
            drawer.visibility = if (drawer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        findViewById<Button>(R.id.btnAddShape).setOnClickListener {
            val shapes = listOf(
                ShapeType.CUBE,
                ShapeType.PYRAMID,
                ShapeType.CONE,
                ShapeType.CYLINDER,
                ShapeType.THIN_PLANE
            )
            AlertDialog.Builder(this)
                .setTitle("Add Preset Shape")
                .setItems(shapes.map { it.name }.toTypedArray()) { _, i ->
                    addPreset(shapes[i], "${shapes[i].name} ${objects.size + 1}")
                }.show()
        }

        findViewById<Button>(R.id.btnImport).setOnClickListener {
            importMeshLauncher.launch(arrayOf("*/*"))
        }

        findViewById<Button>(R.id.btnAddCam).setOnClickListener {
            val cam = CameraObject("cam_${UUID.randomUUID().toString().take(4)}", "Camera ${cameras.size + 1}")
            cameras.add(cam)
            activeCameraId = cam.id
            Toast.makeText(this, "Switched to ${cam.name}", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnGroup).setOnClickListener {
            if (selectedIds.size < 2) {
                Toast.makeText(this, "Select 2+ objects to group (keeps separate physics)", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val grp = SceneGroup("grp_${groups.size + 1}", "Group ${groups.size + 1}", selectedIds.toMutableList())
            groups.add(grp)
            objects.filter { it.id in selectedIds }.forEach { it.groupId = grp.id }
            refreshCameraLinkSpinner()
            Toast.makeText(this, "Grouped ${selectedIds.size} objects", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btnMove).setOnClickListener { gizmoMode = GizmoMode.MOVE }
        findViewById<Button>(R.id.btnRotate).setOnClickListener { gizmoMode = GizmoMode.ROTATE }
        findViewById<Button>(R.id.btnScale).setOnClickListener { gizmoMode = GizmoMode.SCALE }

        val btnPlay = findViewById<Button>(R.id.btnPlay)
        btnPlay.setOnClickListener {
            isPlaying = !isPlaying
            if (isPlaying) physics.launch(objects)
            btnPlay.text = if (isPlaying) "Pause" else "Play"
        }

        findViewById<Button>(R.id.btnReset).setOnClickListener {
            isPlaying = false
            btnPlay.text = "Play"
            physics.reset(objects)
        }

        val spMaterial = findViewById<Spinner>(R.id.spMaterial)
        spMaterial.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            MaterialType.entries.map { it.name }
        )
        spMaterial.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val chosen = MaterialType.entries[pos]
                selectedObjects().forEach { obj ->
                    obj.material.type = chosen
                    val seg = if (chosen == MaterialType.CLOTH) obj.material.clothFaces else obj.material.metalVertexDensity
                    obj.mesh = MeshGenerator.generate(obj.shapeType, seg.coerceAtMost(10))
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        findViewById<SeekBar>(R.id.sbDensity).setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, prog: Int, fromUser: Boolean) {
                // Capped at 10 on mobile GPUs so Adreno 506 stays smooth and within 16-bit index limits
                val seg = (prog + 1).coerceIn(1, 10)
                selectedObjects().forEach { obj ->
                    if (obj.material.type == MaterialType.CLOTH) {
                        obj.material.clothFaces = seg
                    } else {
                        obj.material.metalVertexDensity = seg
                    }
                    obj.mesh = MeshGenerator.generate(obj.shapeType, seg)
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        findViewById<SeekBar>(R.id.sbIntegrity).setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, prog: Int, fromUser: Boolean) {
                selectedObjects().forEach { it.material.metalStructuralIntegrity = prog / 100f }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val etMass = findViewById<EditText>(R.id.etMass)
        etMass.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val m = etMass.text.toString().toFloatOrNull()?.coerceAtLeast(0.1f) ?: return@setOnFocusChangeListener
                selectedObjects().forEach { it.mass = m }
            }
        }

        val etSpeed = findViewById<EditText>(R.id.etSpeed)
        etSpeed.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val speed = etSpeed.text.toString().toFloatOrNull() ?: return@setOnFocusChangeListener
                val targets = selectedObjects()
                val groupIds = targets.mapNotNull { it.groupId }.toSet()
                if (groupIds.isNotEmpty()) {
                    groups.filter { it.id in groupIds }.forEach { it.groupSpeed = speed }
                    objects.filter { it.groupId in groupIds }.forEach { it.initialSpeed = speed }
                } else {
                    targets.forEach { it.initialSpeed = speed }
                }
            }
        }

        findViewById<CheckBox>(R.id.cbGravity).setOnCheckedChangeListener { _, checked ->
            physics.gravityEnabled = checked
        }

        val tvTime = findViewById<TextView>(R.id.tvTimeScale)
        findViewById<SeekBar>(R.id.sbTimeScale).setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, prog: Int, fromUser: Boolean) {
                val scale = (prog / 100f).coerceAtLeast(0.05f)
                physics.timeScale = scale
                tvTime.text = "Time Scale (Slow-Mo): ${"%.2f".format(scale)}x"
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        val spDt = findViewById<Spinner>(R.id.spFixedDt)
        val dtOptions = listOf(1f / 60f, 1f / 120f, 1f / 240f)
        spDt.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("dt 1/60s", "dt 1/120s", "dt 1/240s")
        )
        spDt.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                physics.fixedDt = dtOptions[pos]
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val spSub = findViewById<Spinner>(R.id.spSubsteps)
        val subOptions = listOf(1, 2, 4, 8)
        spSub.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            subOptions.map { "$it substeps" }
        )
        spSub.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                physics.substeps = subOptions[pos]
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        findViewById<Button>(R.id.btnExport).setOnClickListener { showExportDialog() }
    }

    private fun refreshCameraLinkSpinner() {
        val spCamLink = findViewById<Spinner>(R.id.spCamLink)
        val labels = mutableListOf("None")
        val objectIds = mutableListOf<String?>(null)
        val groupIds = mutableListOf<String?>(null)

        objects.forEach {
            labels.add("Obj: ${it.name}")
            objectIds.add(it.id)
            groupIds.add(null)
        }
        groups.forEach {
            labels.add("Grp: ${it.name}")
            objectIds.add(null)
            groupIds.add(it.id)
        }

        spCamLink.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        spCamLink.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val cam = cameras.firstOrNull { it.id == activeCameraId } ?: return
                cam.linkedObjectId = objectIds[pos]
                cam.linkedGroupId = groupIds[pos]
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun setupTouchOrbit() {
        glView.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchX = ev.x
                    lastTouchY = ev.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - lastTouchX
                    val dy = ev.y - lastTouchY
                    lastTouchX = ev.x
                    lastTouchY = ev.y
                    val cam = cameras.firstOrNull { it.id == activeCameraId }
                    val targets = selectedObjects()
                    if (targets.isNotEmpty() && !isPlaying) {
                        targets.forEach { obj ->
                            when (gizmoMode) {
                                GizmoMode.MOVE -> {
                                    obj.position.x += dx * 0.02f
                                    obj.position.y -= dy * 0.02f
                                }
                                GizmoMode.ROTATE -> {
                                    obj.rotation.y += dx * 0.5f
                                    obj.rotation.x += dy * 0.5f
                                }
                                GizmoMode.SCALE -> {
                                    val s = (1f + (dx - dy) * 0.005f).coerceIn(0.2f, 4f)
                                    obj.scale = Vec3(obj.scale.x * s, obj.scale.y * s, obj.scale.z * s)
                                }
                            }
                        }
                    } else if (cam != null) {
                        cam.rotation.y -= dx * 0.25f
                        cam.rotation.x = (cam.rotation.x - dy * 0.25f).coerceIn(-89f, 89f)
                    }
                }
            }
            true
        }
    }

    private fun showExportDialog() {
        val resolutions = arrayOf("854x480 (Fast / Low RAM)", "1280x720 (HD)")
        var resIdx = 0

        AlertDialog.Builder(this)
            .setTitle("Export Render (Slow-Mo ${physics.timeScale}x)")
            .setSingleChoiceItems(resolutions, 0) { _, i -> resIdx = i }
            .setPositiveButton("Render") { _, _ ->
                if (isExporting) return@setPositiveButton
                isPlaying = false
                isExporting = true
                findViewById<Button>(R.id.btnPlay).text = "Play"

                val (w, h) = if (resIdx == 0) 854 to 480 else 1280 to 720
                val out = File(getExternalFilesDir(null), "sim_${System.currentTimeMillis()}.mp4")
                Toast.makeText(this, "Rendering ${w}x${h}...", Toast.LENGTH_SHORT).show()

                Thread {
                    try {
                        val exportRenderer = GLRenderer(
                            getObjects = { objects },
                            getGroups = { groups },
                            getCameras = { cameras },
                            getActiveCameraId = { activeCameraId },
                            getSelectedObjectId = { null },
                            onTick = {}
                        )
                        val exporter = VideoExporter(w, h, 30, 5f, physics.timeScale)
                        exporter.export(out, physics, objects, exportRenderer)
                        runOnUiThread {
                            Toast.makeText(this, "Saved: ${out.absolutePath}", Toast.LENGTH_LONG).show()
                        }
                    } catch (e: Exception) {
                        runOnUiThread { showErrorDialog("Export Error", e) }
                    } finally {
                        isExporting = false
                    }
                }.start()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun addPreset(type: ShapeType, name: String) {
        val obj = SceneObject(
            id = UUID.randomUUID().toString(),
            name = name,
            shapeType = type,
            position = Vec3((objects.size - 1) * 1.5f, 1.5f, 0f),
            mesh = MeshGenerator.generate(type, 4)
        )
        objects.add(obj)
        selectedIds.clear()
        selectedIds.add(obj.id)
        if (::glView.isInitialized) {
            refreshCameraLinkSpinner()
        }
    }

    private fun selectedObjects(): List<SceneObject> = objects.filter { it.id in selectedIds }
}
