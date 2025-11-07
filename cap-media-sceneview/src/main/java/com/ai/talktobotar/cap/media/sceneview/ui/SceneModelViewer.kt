package com.ai.talktobotar.cap.media.sceneview.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.graphics.PixelFormat
import android.opengl.Matrix
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.viewinterop.AndroidView
import com.ai.talktobotar.core.designsystem.R
import com.google.android.filament.Camera
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.View
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.node.ModelNode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.tan

@Stable
data class SceneModelController internal constructor(
    val swap: (String) -> Unit,
    val rotateY: (Float) -> Unit,
    val lookAt: (Float, Float, Float) -> Unit,
    val goTo: (Float, Float, Float, Long) -> Unit,
    val jump: (Float, Long) -> Unit,
    val dodge: (Float, Long, Boolean) -> Unit,
)

/**
 * Scene viewer chuẩn hoá:
 * - Transparent SurfaceView + Filament
 * - Load/swap GLB giữ nguyên world transform (không double-free)
 * - Gesture: kéo theo mặt phẳng y, 2 ngón xoay yaw, snap-back vị trí + yaw
 * - Auto-fit theo bounding box
 * - Tính anchor (x, y, scale) theo đỉnh model và trả ra onAnchorChanged để UI vẽ bubble
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
fun SceneModelViewer(
    glbPath: String,
    modifier: Modifier = Modifier,
    userScale: Float = 0.8f,
    onReady: (() -> Unit)? = null,
    onControllerReady: ((SceneModelController) -> Unit)? = null,
    onAnchorChanged: ((xPx: Int, yPx: Int, scale: Float) -> Unit)? = null
) {
    val inPreview = LocalInspectionMode.current
    if (inPreview) return

    var sceneViewRef by remember { mutableStateOf<SceneView?>(null) }
    var modelNodeRef by remember { mutableStateOf<ModelNode?>(null) }
    var currentModelPath by remember(glbPath) { mutableStateOf(glbPath) }

    // Dùng để scale bubble dựa trên chiều cao hiển thị ban đầu của model
    var baseModelScreenHeightPx by remember { mutableStateOf(0) }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SceneView(ctx).apply {
                sceneViewRef = this

                // Transparent SurfaceView on top
                (this as SurfaceView).apply {
                    setZOrderOnTop(true)
                    holder.setFormat(PixelFormat.TRANSLUCENT)
                }

                // Filament transparent background
                scene.skybox = null
                view.blendMode = View.BlendMode.TRANSLUCENT
                renderer.clearOptions = renderer.clearOptions.apply { clear = true }

                // Basic directional light
                runCatching {
                    val eng = engine
                    val sun = EntityManager.get().create()
                    LightManager.Builder(LightManager.Type.DIRECTIONAL).apply {
                        color(1f, 1f, 1f)
                        intensity(100_000f)
                        direction(0f, -1f, -0.4f)
                        castShadows(true)
                    }.build(eng, sun)
                    scene.addEntity(sun)

                    addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: android.view.View) {}
                        override fun onViewDetachedFromWindow(v: android.view.View) {
                            runCatching { scene.removeEntity(sun) }
                            runCatching { eng.destroyEntity(sun) }
                        }
                    })
                }

                // ===== Helpers =====
                fun getCameraOrNull(): Camera? =
                    runCatching { view.camera }.getOrNull()

                fun getViewMatrixCompat(cam: Camera?, out: FloatArray) {
                    if (cam != null) {
                        try { cam.getViewMatrix(out); return } catch (_: Throwable) {}
                    }
                    Matrix.setIdentityM(out, 0)
                }

                fun getProjectionMatrixCompat(
                    cam: Camera?,
                    out: FloatArray,
                    fovDeg: Float = 45f,
                    near: Float = 0.05f,
                    far: Float = 1000f
                ) {
                    if (cam != null) {
                        try {
                            val m = cam.javaClass.methods.firstOrNull {
                                it.name == "getProjectionMatrix" &&
                                        it.parameterTypes.size == 1 &&
                                        it.parameterTypes[0] == FloatArray::class.java
                            }
                            if (m != null) { m.invoke(cam, out); return }
                        } catch (_: Throwable) {}
                        try {
                            val m2 = cam.javaClass.methods.firstOrNull {
                                it.name == "getProjection" &&
                                        it.parameterTypes.size == 1 &&
                                        it.parameterTypes[0] == FloatArray::class.java
                            }
                            if (m2 != null) { m2.invoke(cam, out); return }
                        } catch (_: Throwable) {}
                    }
                    val w = width.coerceAtLeast(1)
                    val h = height.coerceAtLeast(1)
                    val aspect = w.toFloat() / h.toFloat()
                    Matrix.perspectiveM(out, 0, fovDeg, aspect, near, far)
                }

                fun worldToScreen(x: Float, y: Float, z: Float, fovDeg: Float = 45f): Pair<Float, Float>? {
                    val cam = getCameraOrNull()
                    val viewM = FloatArray(16)
                    val projM = FloatArray(16)
                    getViewMatrixCompat(cam, viewM)
                    getProjectionMatrixCompat(cam, projM, fovDeg)
                    val world = floatArrayOf(x, y, z, 1f)
                    val view = FloatArray(4)
                    val clip = FloatArray(4)
                    Matrix.multiplyMV(view, 0, viewM, 0, world, 0)
                    Matrix.multiplyMV(clip, 0, projM, 0, view, 0)
                    val w = clip[3]
                    if (w == 0f) return null
                    val ndcX = clip[0] / w
                    val ndcY = clip[1] / w
                    val ndcZ = clip[2] / w
                    if (ndcZ < -1f || ndcZ > 1f) return null
                    val sx = (ndcX * 0.5f + 0.5f) * this.width
                    val sy = (1f - (ndcY * 0.5f + 0.5f)) * this.height
                    return sx to sy
                }

                fun screenRay(sx: Float, sy: Float): Pair<FloatArray, FloatArray>? {
                    val cam = getCameraOrNull() ?: return null
                    val view = FloatArray(16)
                    val proj = FloatArray(16)
                    getViewMatrixCompat(cam, view)
                    getProjectionMatrixCompat(cam, proj)

                    val vp = FloatArray(16).apply { Matrix.multiplyMM(this, 0, proj, 0, view, 0) }
                    val invVP = FloatArray(16)
                    if (!Matrix.invertM(invVP, 0, vp, 0)) return null

                    val nx = (2f * sx / (width.coerceAtLeast(1)) - 1f)
                    val ny = (1f - 2f * sy / (height.coerceAtLeast(1)))
                    val pNear = floatArrayOf(nx, ny, -1f, 1f)
                    val pFar  = floatArrayOf(nx, ny,  1f, 1f)

                    val nearW = FloatArray(4)
                    val farW  = FloatArray(4)
                    Matrix.multiplyMV(nearW, 0, invVP, 0, pNear, 0)
                    Matrix.multiplyMV(farW, 0, invVP, 0, pFar , 0)
                    for (i in 0..2) {
                        nearW[i] /= nearW[3]
                        farW[i]  /= farW[3]
                    }
                    val origin = floatArrayOf(nearW[0], nearW[1], nearW[2])
                    val dir = floatArrayOf(farW[0] - nearW[0], farW[1] - nearW[1], farW[2] - nearW[2])
                    val len = sqrt(dir[0]*dir[0] + dir[1]*dir[1] + dir[2]*dir[2])
                    if (len > 1e-6f) { dir[0]/=len; dir[1]/=len; dir[2]/=len }
                    return origin to dir
                }

                fun intersectRayPlaneY(origin: FloatArray, dir: FloatArray, yPlane: Float): FloatArray? {
                    val dy = dir[1]
                    if (abs(dy) < 1e-6f) return null
                    val t = (yPlane - origin[1]) / dy
                    if (t < 0f) return null
                    return floatArrayOf(origin[0] + dir[0]*t, yPlane, origin[2] + dir[2]*t)
                }

                // ===== Cleanup & swap =====
                var isSwapping = false
                var pendingLoadId = 0
                var snapBackAnimator: ValueAnimator? = null
                fun cancelSnapAnim() { snapBackAnimator?.cancel(); snapBackAnimator = null }

                // Dọn node AN TOÀN: không phá entity trực tiếp
                fun removeAndDestroyNode(node: ModelNode) {
                    runCatching { node.onFrame = null }
                    // Gỡ khỏi cây scene qua API node
                    runCatching { removeChildNode(node) }
                    // Hủy node để thư viện tự thu hồi gltfio/filament resources
                    runCatching { node.destroy() }
                }

                fun swapModel(overridePath: String, keepWorldMatrixFrom: ModelNode?) {
                    if (isSwapping) return
                    isSwapping = true
                    val loadId = ++pendingLoadId

                    // Reset mốc scale anchor khi đổi model
                    baseModelScreenHeightPx = 0

                    val tm = engine.transformManager
                    val oldWorld = FloatArray(16)
                    val hasOldWorld = keepWorldMatrixFrom?.let { old ->
                        val inst = tm.getInstance(old.entity)
                        if (inst != 0) {
                            runCatching { tm.getWorldTransform(inst, oldWorld) }
                                .onFailure { tm.getTransform(inst, oldWorld) }
                            true
                        } else false
                    } ?: false

                    modelLoader.loadModelInstanceAsync(overridePath) { instance ->
                        post {
                            if (!isAttachedToWindow || loadId != pendingLoadId || instance == null) {
                                isSwapping = false
                                return@post
                            }
                            val newNode = ModelNode(modelInstance = instance, autoAnimate = true)
                            addChildNode(newNode)

                            if (hasOldWorld) {
                                val instNew = tm.getInstance(newNode.entity)
                                if (instNew != 0) runCatching { tm.setTransform(instNew, oldWorld) }
                            }

                            modelNodeRef?.let { removeAndDestroyNode(it) }
                            modelNodeRef = newNode
                            currentModelPath = overridePath
                            isSwapping = false
                        }
                    }
                }

                fun applyYaw(node: ModelNode, yawDeg: Float) {
                    val eng = engine
                    val tm = eng.transformManager
                    val inst = tm.getInstance(node.entity)
                    if (inst == 0) return
                    val M = FloatArray(16).also { tm.getTransform(inst, it) }
                    val R = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
                    Matrix.rotateM(R, 0, yawDeg, 0f, 1f, 0f)
                    val out = FloatArray(16)
                    Matrix.multiplyMM(out, 0, R, 0, M, 0)
                    tm.setTransform(inst, out)
                }

                // ===== Anchor tracker (để vẽ bubble ở layer Compose) =====
                val tmpM = FloatArray(16)
                val tmpWorld4 = FloatArray(4)
                val localCorners = Array(8) { FloatArray(4) }
                var frameSkip = 0

                fun computeAnchor(sv: SceneView, node: ModelNode): Triple<Int, Int, Float>? {
                    val box = node.boundingBox
                    val c = box.center
                    val h = box.halfExtent

                    fun setCorner(i: Int, x: Float, y: Float, z: Float) {
                        localCorners[i][0] = x; localCorners[i][1] = y; localCorners[i][2] = z; localCorners[i][3] = 1f
                    }
                    setCorner(0, c[0]-h[0], c[1]-h[1], c[2]-h[2])
                    setCorner(1, c[0]-h[0], c[1]-h[1], c[2]+h[2])
                    setCorner(2, c[0]-h[0], c[1]+h[1], c[2]-h[2])
                    setCorner(3, c[0]-h[0], c[1]+h[1], c[2]+h[2])
                    setCorner(4, c[0]+h[0], c[1]-h[1], c[2]-h[2])
                    setCorner(5, c[0]+h[0], c[1]-h[1], c[2]+h[2])
                    setCorner(6, c[0]+h[0], c[1]+h[1], c[2]-h[2])
                    setCorner(7, c[0]+h[0], c[1]+h[1], c[2]+h[2])

                    val tm = engine.transformManager
                    val inst = tm.getInstance(node.entity)
                    if (inst == 0) return null
                    try { tm.getWorldTransform(inst, tmpM) } catch (_: Throwable) { tm.getTransform(inst, tmpM) }

                    var yTop = Float.POSITIVE_INFINITY
                    var yBot = Float.NEGATIVE_INFINITY
                    val screenPts = Array(8) { FloatArray(2) }

                    for (i in 0 until 8) {
                        Matrix.multiplyMV(tmpWorld4, 0, tmpM, 0, localCorners[i], 0)
                        val sp = worldToScreen(tmpWorld4[0], tmpWorld4[1], tmpWorld4[2]) ?: return null
                        screenPts[i][0] = sp.first.toFloat()
                        screenPts[i][1] = sp.second.toFloat()
                        if (screenPts[i][1] < yTop) yTop = screenPts[i][1]
                        if (screenPts[i][1] > yBot) yBot = screenPts[i][1]
                    }

                    val screenH = (yBot - yTop).coerceAtLeast(1f)
                    if (baseModelScreenHeightPx <= 0) baseModelScreenHeightPx = screenH.toInt()

                    val eps = screenH * 0.12f
                    var sumX = 0f; var cnt = 0
                    for (i in 0 until 8) {
                        if (screenPts[i][1] - yTop <= eps) { sumX += screenPts[i][0]; cnt++ }
                    }
                    val xTopAvg = if (cnt > 0) sumX / cnt else screenPts.minBy { it[1] }[0]
                    val lift = screenH * 0.85f

                    val ax = xTopAvg.toInt()
                    val ay = (yTop - lift).toInt()
                    val scale = (screenH / baseModelScreenHeightPx.toFloat()).coerceIn(0.6f, 1.4f)
                    return Triple(ax, ay, scale)
                }

                val anchorFrameCallback = object : Choreographer.FrameCallback {
                    override fun doFrame(frameTimeNanos: Long) {
                        frameSkip = (frameSkip + 1) % 2
                        if (frameSkip != 0) {
                            Choreographer.getInstance().postFrameCallback(this)
                            return
                        }
                        val sv = sceneViewRef
                        val node = modelNodeRef
                        if (sv != null && node != null && sv.isAttachedToWindow) {
                            runCatching { computeAnchor(sv, node) }.getOrNull()?.let {
                                onAnchorChanged?.invoke(it.first, it.second, it.third)
                            }
                            Choreographer.getInstance().postFrameCallback(this)
                        }
                    }
                }

                fun startAnchorTracker() =
                    Choreographer.getInstance().postFrameCallback(anchorFrameCallback)
                fun stopAnchorTracker() =
                    Choreographer.getInstance().removeFrameCallback(anchorFrameCallback)

                // ===== Gestures =====
                var modelNode: ModelNode? = null
                var downX = 0f
                var startYaw = 0f
                var groundYForDrag = 0f
                val degPerPx = 0.35f
                val thresholdPx = 6f * resources.displayMetrics.density
                var originalPos: Position? = null
                var originalYawDeg: Float = 0f

                // Helper: lấy yaw từ transform local (giả định ta chỉ xoay theo Y ở gesture)
                fun getYawDeg(node: ModelNode): Float {
                    val tm = engine.transformManager
                    val inst = tm.getInstance(node.entity)
                    if (inst == 0) return 0f
                    val M = FloatArray(16).also { tm.getTransform(inst, it) }
                    val cosY = M[0]
                    val sinY = M[8]  // row0 col2 => index 8 (column-major)
                    return Math.toDegrees(kotlin.math.atan2(sinY.toDouble(), cosY.toDouble())).toFloat()
                }

                // Snap back vị trí + yaw
                fun snapBack(node: ModelNode, toPos: Position, toYawDeg: Float, durationMs: Long = 220L) {
                    cancelSnapAnim()
                    val fromPos = node.worldPosition
                    val fromYaw = getYawDeg(node)

                    if (fromPos == toPos && kotlin.math.abs(fromYaw - toYawDeg) < 0.01f) return

                    snapBackAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = durationMs
                        addUpdateListener {
                            val t = it.animatedValue as Float
                            val u = 1f - (1f - t) * (1f - t) // ease-out quad

                            // Lerp position
                            val nx = fromPos.x + (toPos.x - fromPos.x) * u
                            val ny = fromPos.y + (toPos.y - fromPos.y) * u
                            val nz = fromPos.z + (toPos.z - fromPos.z) * u
                            node.worldPosition = Position(nx, ny, nz)

                            // Lerp yaw: tính target yaw tức thời rồi apply delta nhỏ
                            val targetYawNow = fromYaw + (toYawDeg - fromYaw) * u
                            val curYaw = getYawDeg(node)
                            val delta = targetYawNow - curYaw
                            if (kotlin.math.abs(delta) > 1e-3f) applyYaw(node, delta)
                        }
                        start()
                    }
                }

                isClickable = true
                isFocusable = true
                isFocusableInTouchMode = true

                setOnTouchListener { _, ev ->
                    val node = modelNode ?: return@setOnTouchListener false
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            parent?.requestDisallowInterceptTouchEvent(true)
                            downX = ev.x
                            startYaw = 0f
                            originalPos = node.worldPosition
                            originalYawDeg = getYawDeg(node)        // LƯU YAW GỐC
                            groundYForDrag = originalPos?.y ?: node.worldPosition.y
                            cancelSnapAnim()
                            true
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> true
                        MotionEvent.ACTION_MOVE -> {
                            if (ev.pointerCount >= 2) {
                                val x0 = ev.getX(0)
                                val x1 = ev.getX(1)
                                val avgX = (x0 + x1) * 0.5f
                                val dx = avgX - downX
                                if (abs(dx) > thresholdPx) {
                                    val delta = (dx - startYaw) * degPerPx
                                    startYaw = dx
                                    applyYaw(node, delta)
                                }
                                true
                            } else {
                                val sx = ev.x
                                val sy = ev.y
                                val ray = screenRay(sx, sy)
                                if (ray != null) {
                                    val (origin, dir) = ray
                                    val hit = intersectRayPlaneY(origin, dir, groundYForDrag)
                                    if (hit != null) {
                                        node.worldPosition = Position(hit[0], groundYForDrag, hit[2])
                                    }
                                }
                                true
                            }
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            parent?.requestDisallowInterceptTouchEvent(false)
                            originalPos?.let { pos ->
                                // TRẢ CẢ POS + YAW VỀ BAN ĐẦU
                                snapBack(node, pos, originalYawDeg, 220L)
                            }
                            true
                        }
                        else -> false
                    }
                }

                // ===== Load initial model + fit =====
                modelLoader.loadModelInstanceAsync(glbPath) { instance ->
                    post {
                        if (instance != null && isAttachedToWindow) {
                            val node = ModelNode(modelInstance = instance, autoAnimate = true)
                            addChildNode(node)
                            modelNode = node
                            modelNodeRef = node
                            currentModelPath = glbPath

                            baseModelScreenHeightPx = 0

                            // Fit theo bbox + đặt vị trí đẹp
                            post {
                                val box = node.boundingBox
                                val c   = box.center
                                val h   = box.halfExtent

                                val FOV_DEG = 45f
                                val BASE_DIST_FOR_SCALE = 3.0f
                                val DIST_FOR_POSITION   = 5.0f
                                val FILL = 0.12f
                                val SIZE_BIAS = 0.95f
                                val CAMERA_MINUS_Z = true
                                val MIN_CLEARANCE = 0.6f

                                val centerX = c[0]; val centerY = c[1]; val centerZ = c[2]
                                val halfX   = h[0]; val halfY = h[1]; val halfZ  = h[2]

                                val fovRadHalf = Math.toRadians((FOV_DEG / 2f).toDouble())
                                val worldH_forScale = (2f * BASE_DIST_FOR_SCALE * tan(fovRadHalf)).toFloat()
                                val modelH = (halfY * 2f).coerceAtLeast(1e-4f)
                                val uniformScale = (FILL * worldH_forScale / modelH * SIZE_BIAS)
                                    .coerceIn(0.05f, 200f) * userScale

                                val rXZ = uniformScale * sqrt(halfX*halfX + halfZ*halfZ)
                                val distFinal = max(DIST_FOR_POSITION, rXZ + MIN_CLEARANCE)
                                val worldVisibleH = (2f * distFinal * tan(fovRadHalf)).toFloat()

                                val dm = resources.displayMetrics
                                val bottomPx  = 24f * dm.density
                                val viewHpx   = height.coerceAtLeast(1)
                                val padBottomWorld = worldVisibleH * (bottomPx / viewHpx.toFloat())
                                val marginBottomWorld = worldVisibleH * 0.08f

                                val bottomTargetY = -worldVisibleH/2f + padBottomWorld + marginBottomWorld
                                val pivotY = bottomTargetY + uniformScale * halfY
                                val pivotZ = if (CAMERA_MINUS_Z) -distFinal else +distFinal

                                val eng = engine
                                val tm = eng.transformManager
                                val inst = tm.getInstance(node.entity)
                                if (inst != 0) {
                                    val M = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
                                    Matrix.scaleM(M, 0, uniformScale, uniformScale, uniformScale)
                                    Matrix.translateM(M, 0, -centerX, -centerY, -centerZ)
                                    val Mtrans = FloatArray(16).also {
                                        Matrix.setIdentityM(it, 0)
                                        Matrix.translateM(it, 0, 0f, pivotY, pivotZ)
                                    }
                                    val out = FloatArray(16)
                                    Matrix.multiplyMM(out, 0, Mtrans, 0, M, 0)
                                    tm.setTransform(inst, out)
                                }

                                // Bắt đầu theo dõi anchor để vẽ bubble ở Compose
                                startAnchorTracker()
                                onReady?.invoke()
                            }
                        }
                    }
                }

                // Tag để controller gọi swap
                setTag(R.id.tag_swap_model) { path: String, keepFrom: ModelNode? ->
                    swapModel(path, keepFrom)
                }

                addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: android.view.View) {}
                    override fun onViewDetachedFromWindow(v: android.view.View) {
                        // Ngừng tracker, hủy pending loads và dọn node an toàn
                        Choreographer.getInstance().removeFrameCallback(anchorFrameCallback)
                        cancelSnapAnim()
                        pendingLoadId++
                        modelNodeRef?.let { removeAndDestroyNode(it) }
                        modelNodeRef = null
                    }
                })
            }
        }
    )

    // Expose controller ra Feature khi đã sẵn sàng
    LaunchedEffect(sceneViewRef, modelNodeRef) {
        val sv = sceneViewRef ?: return@LaunchedEffect
        val ctrl = SceneModelController(
            swap = { path ->
                val keep = modelNodeRef
                @Suppress("UNCHECKED_CAST")
                (sv.getTag(R.id.tag_swap_model) as? (String, ModelNode?) -> Unit)?.invoke(path, keep)
            },
            rotateY = { deg -> modelNodeRef?.let { node ->
                val eng = sv.engine
                val tm = eng.transformManager
                val inst = tm.getInstance(node.entity)
                if (inst != 0) {
                    val M = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
                    val R = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
                    val cur = FloatArray(16).also { tm.getTransform(inst, it) }
                    Matrix.rotateM(R, 0, deg, 0f, 1f, 0f)
                    Matrix.multiplyMM(M, 0, R, 0, cur, 0)
                    tm.setTransform(inst, M)
                }
            }},
            lookAt = { x, y, z -> modelNodeRef?.lookTowards(Position(x, y, z)) },
            goTo = { x, y, z, ms -> modelNodeRef?.let { node ->
                val start = node.worldPosition
                val t0 = System.nanoTime()
                fun step() {
                    val u = (((System.nanoTime() - t0) / 1_000_000f) / ms).coerceIn(0f, 1f)
                    val eased = if (u < .5f) 4*u*u*u else 1 - (-2*u+2).let { it*it*it }/2
                    node.worldPosition = Position(
                        start.x + (x - start.x) * eased,
                        start.y + (y - start.y) * eased,
                        start.z + (z - start.z) * eased
                    )
                    if (u < 1f) Choreographer.getInstance().postFrameCallback { step() }
                }
                Choreographer.getInstance().postFrameCallback { step() }
            }},
            jump = { h, ms -> modelNodeRef?.let { node ->
                val start = node.worldPosition
                val t0 = System.nanoTime()
                fun step() {
                    val u = (((System.nanoTime() - t0) / 1_000_000f) / ms).coerceIn(0f, 1f)
                    val yOffset = 4f * h * u * (1f - u)
                    node.worldPosition = Position(start.x, start.y + yOffset, start.z)
                    if (u < 1f) Choreographer.getInstance().postFrameCallback { step() }
                    else node.worldPosition = start
                }
                Choreographer.getInstance().postFrameCallback { step() }
            }},
            dodge = { d, ms, left -> modelNodeRef?.let { node ->
                val start = node.worldPosition
                val dx = if (left) -d else d
                val t0 = System.nanoTime()
                fun step() {
                    val u = (((System.nanoTime() - t0) / 1_000_000f) / ms).coerceIn(0f, 1f)
                    val eased = 1 - (1 - u) * (1 - u)
                    node.worldPosition = Position(start.x + dx * eased, start.y, start.z)
                    if (u < 1f) Choreographer.getInstance().postFrameCallback { step() }
                }
                Choreographer.getInstance().postFrameCallback { step() }
            }}
        )
        onControllerReady?.invoke(ctrl)
    }
}
