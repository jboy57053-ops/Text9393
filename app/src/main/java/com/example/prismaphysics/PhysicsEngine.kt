enum class GizmoAxis { NONE, X, Y, Z }

private var camYaw = 35f
private var camPitch = 25f
private var camDistance = 9f
private var activeAxis = GizmoAxis.NONE
private var lastTouchX = 0f
private var lastTouchY = 0f

private fun handleSceneTouch(
    event: android.view.MotionEvent,
    selectedPos: FloatArray,
    onMoveSelectedAxis: (GizmoAxis, Float) -> Unit,
    onSelectObjectAtScreen: (Float, Float) -> Unit
) {
    when (event.actionMasked) {
        android.view.MotionEvent.ACTION_DOWN -> {
            lastTouchX = event.x
            lastTouchY = event.y
            activeAxis = hitTestAxisArrow(event.x, event.y, selectedPos)
            if (activeAxis == GizmoAxis.NONE) {
                onSelectObjectAtScreen(event.x, event.y)
            }
        }
        android.view.MotionEvent.ACTION_MOVE -> {
            if (event.pointerCount >= 2) {
                // Two-finger drag zooms camera
                val dy = event.y - lastTouchY
                camDistance = (camDistance + dy * 0.03f).coerceIn(3f, 25f)
            } else {
                val dx = event.x - lastTouchX
                val dy = event.y - lastTouchY
                if (activeAxis != GizmoAxis.NONE) {
                    val delta = when (activeAxis) {
                        GizmoAxis.X -> dx * 0.02f
                        GizmoAxis.Y -> -dy * 0.02f
                        GizmoAxis.Z -> dy * 0.02f
                        GizmoAxis.NONE -> 0f
                    }
                    onMoveSelectedAxis(activeAxis, delta)
                } else {
                    camYaw += dx * 0.35f
                    camPitch = (camPitch + dy * 0.35f).coerceIn(-80f, 80f)
                }
            }
            lastTouchX = event.x
            lastTouchY = event.y
        }
        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
            activeAxis = GizmoAxis.NONE
        }
    }
}

private fun hitTestAxisArrow(x: Float, y: Float, selectedScreenXY: FloatArray): GizmoAxis {
    // Replace with projected screen-space endpoints for X/Y/Z arrows;
    // return GizmoAxis.NONE when tapping outside all three handles.
    val dx = x - selectedScreenXY[0]
    val dy = y - selectedScreenXY[1]
    if (dx * dx + dy * dy > 180f * 180f) return GizmoAxis.NONE
    return if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) GizmoAxis.X else GizmoAxis.Y
}
