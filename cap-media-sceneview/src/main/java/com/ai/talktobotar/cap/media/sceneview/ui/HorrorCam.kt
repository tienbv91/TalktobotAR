/*
package com.ai.talktobotar.feature.home

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.MediaPlayer
import android.media.audiofx.EnvironmentalReverb
import android.media.audiofx.Equalizer
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.ARSceneView
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Scale
import io.github.sceneview.node.ModelNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HorrorCamV7(
    modifier: Modifier = Modifier,
    enableGhost: Boolean = true,
    ghostModelPath: String = "models/ghost.glb",
    autoTorch: Boolean = true,
    torchThreshold: Float = 0.32f,
) {
    val context = LocalContext.current

    // ===== Permission =====
    var camOk by remember { mutableStateOf(false) }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { camOk = it }
    LaunchedEffect(Unit) { camPerm.launch(Manifest.permission.CAMERA) }
    if (!camOk) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Text("Need CAMERA permission", color = Color.White)
        }
        return
    }

    // ===== Torch (CameraManager) =====
    val camManager = remember { context.getSystemService(Context.CAMERA_SERVICE) as CameraManager }
    val backCameraId by remember {
        mutableStateOf(
            camManager.cameraIdList.firstOrNull { id ->
                runCatching {
                    camManager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }.getOrDefault(false)
            } ?: camManager.cameraIdList.firstOrNull() ?: "0"
        )
    }
    val setTorch: (Boolean) -> Unit = { on -> runCatching { camManager.setTorchMode(backCameraId, on) } }

// ===== Recording via Foreground Service (MediaProjection) =====
    val mpManager = remember { context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager }

// KHÔNG giữ MediaProjection/MediaRecorder/VDisplay trong UI nữa
    var isRec by remember { mutableStateOf(false) }
    var recSec by remember { mutableStateOf(0L) }
    val scope = rememberCoroutineScope()

// Launcher xin quyền chụp màn hình → start ForegroundService
    val requestCapture = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val start = Intent(context, HorrorCaptureService::class.java).apply {
                action = HorrorCaptureService.ACTION_START
                putExtra(HorrorCaptureService.EXTRA_RESULT_CODE, res.resultCode)
                putExtra(HorrorCaptureService.EXTRA_DATA_INTENT, res.data)
            }
            ContextCompat.startForegroundService(context, start)

            isRec = true
            recSec = 0
            scope.launch { while (isRec) { delay(1000); recSec++ } }
        }
    }

    fun startRecording() {
        // Yêu cầu người dùng cấp quyền MediaProjection (hệ thống hiển thị prompt)
        requestCapture.launch(mpManager.createScreenCaptureIntent())
    }

    fun stopRecording() {
        // Yêu cầu service dừng & giải phóng MediaProjection/Recorder/VirtualDisplay
        val stop = Intent(context, HorrorCaptureService::class.java).apply {
            action = HorrorCaptureService.ACTION_STOP
        }
        context.startService(stop)
        isRec = false
    }


    // ===== Ambient Audio =====
    val ambientPlayer = remember {
        try { MediaPlayer.create(context, context.resources.getIdentifier("ambient_loop", "raw", context.packageName)).apply { isLooping = true } }
        catch (_: Exception) { null }
    }
    DisposableEffect(Unit) {
        val sessionId = ambientPlayer?.audioSessionId ?: 0
        val reverb = if (sessionId != 0) EnvironmentalReverb(0, sessionId).apply {
            decayTime = 3000
            reverbLevel = -1000
            setEnabled(true)
        } else null
        val eq = if (sessionId != 0) Equalizer(0, sessionId).apply { setEnabled(true) } else null
        ambientPlayer?.start()
        onDispose {
            ambientPlayer?.stop(); ambientPlayer?.release()
            reverb?.release(); eq?.release()
            runCatching { setTorch(false) }
        }
    }

    // ===== FX State =====
    var fxGhost by remember { mutableStateOf(enableGhost) }
    var fxCrt by remember { mutableStateOf(true) }
    var fxVignette by remember { mutableStateOf(true) }
    var fxGrain by remember { mutableStateOf(true) }
    var fxChromAb by remember { mutableStateOf(true) }
    var fxColorGrade by remember { mutableStateOf(false) }
    var fxJitter by remember { mutableStateOf(true) }

    val t = rememberInfiniteTransition(label = "fx")
    val scan by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "scan")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "pulse")
    // TV static phases
    val tvRoll by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = LinearEasing)), label = "tvRoll")
    val tvTear by t.animateFloat(0f, 1f, infiniteRepeatable(tween(500, easing = LinearEasing)), label = "tvTear")

    var modelLoader by remember { mutableStateOf<ModelLoader?>(null) }
    var ghostNode by remember { mutableStateOf<ModelNode?>(null) }
    var ghostVisible by remember { mutableStateOf(false) }
    var coolingDown by remember { mutableStateOf(false) }

    // === Scare FX (flicker + glitch) ===
    val flicker = remember { Animatable(0f) }     // 0..1
    val glitchAmp = remember { Animatable(0f) }   // 0..1
    var scareJob: Job? by remember { mutableStateOf<Job?>(null) }

// đặt bounds rõ ràng để tránh giá trị lạc
    LaunchedEffect(Unit) {
        flicker.updateBounds(0f, 1f)
        glitchAmp.updateBounds(0f, 1f)
    }

    fun triggerScareFX(scopeLocal: CoroutineScope) {
        scareJob?.cancel()
        scareJob = scopeLocal.launch {
            // đảm bảo dừng anim cũ, đưa về giá trị hợp lệ
            runCatching { flicker.stop() }
            runCatching { glitchAmp.stop() }
            glitchAmp.snapTo(0f)
            // ↑ tránh depend vào default initialVelocity; set = 0f rõ ràng
            glitchAmp.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 120, easing = LinearEasing),
                initialVelocity = 0f
            )
            glitchAmp.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 380, easing = LinearEasing),
                initialVelocity = 0f
            )

            flicker.snapTo(0f)
            val blips = listOf(1f, 0f, 0.9f, 0f, 0.7f, 0f)
            for ((i, v) in blips.withIndex()) {
                flicker.animateTo(
                    targetValue = v,
                    animationSpec = tween(
                        durationMillis = if (i % 2 == 0) 45 else 70,
                        easing = LinearEasing
                    ),
                    initialVelocity = 0f
                )
            }
            flicker.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 220, easing = LinearEasing),
                initialVelocity = 0f
            )
        }
    }

// === Omen FX (tăng noise/banding trước khi ma xuất hiện) ===
    val omenAmp = remember { Animatable(0f) }   // 0..1
    var omenJob: Job? by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(Unit) { omenAmp.updateBounds(0f, 1f) }

    fun triggerOmen(scopeLocal: CoroutineScope) {
        omenJob?.cancel()
        omenJob = scopeLocal.launch {
            runCatching { omenAmp.stop() }
            omenAmp.snapTo(0f)
            omenAmp.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 180, easing = LinearEasing),
                initialVelocity = 0f
            )
            delay(220)
            omenAmp.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 420, easing = LinearEasing),
                initialVelocity = 0f
            )
        }
    }


    // === Darkness (tối) & Ground (mặt đất) ===
    var sceneBrightness by remember { mutableStateOf(1f) }
    val darkness = remember(sceneBrightness) {
        val d = (0.8f - sceneBrightness) / 0.8f
        d.coerceIn(0f, 1f)   // 0 = sáng, 1 = rất tối
    }
    var groundY by remember { mutableStateOf<Float?>(null) }

    Box(modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { ctx ->
            ARSceneView(ctx).apply {
                planeRenderer.isEnabled = false
                modelLoader = this.modelLoader

                onSessionUpdated = { _: Session, frame: Frame ->
                    val brightness = frame.lightEstimate?.pixelIntensity ?: 1f
                    sceneBrightness = brightness
                    if (autoTorch) setTorch(brightness < torchThreshold)

                    // update ground plane (floor)
                    runCatching {
                        val planes = frame.getUpdatedTrackables(Plane::class.java)
                        val floor = planes
                            .filter { it.trackingState == TrackingState.TRACKING && it.type == Plane.Type.HORIZONTAL_UPWARD_FACING }
                            .maxByOrNull { it.extentX * it.extentZ }
                        floor?.let { p -> groundY = p.centerPose.ty() }
                    }

                    // Giữ ghost nhìn về camera
                    val camPos = this.cameraNode.worldPosition
                    ghostNode?.lookAt(camPos)

                    // Spawn có "omen" trước, và chỉ khi đã có groundY
                    if (fxGhost && !ghostVisible && !coolingDown && brightness < 0.4f && Random.nextFloat() < 0.015f) {
                        val gy = groundY
                        if (gy != null) {
                            triggerOmen(scope)
                            scope.launch {
                                delay(550) // thời gian điềm báo
                                if (!ghostVisible && !coolingDown) {
                                    val loader = modelLoader
                                    if (loader != null) {
                                        val instance = runCatching { loader.createModelInstance(ghostModelPath) }.getOrNull()
                                        if (instance != null) {
                                            val dz = -(1.2f + Random.nextFloat() * 0.6f)
                                            val dx = (-0.3f + Random.nextFloat() * 0.6f)
                                            // đặt dưới mặt đất 12–35cm
                                            val dy = gy - (0.12f + Random.nextFloat() * 0.23f)

                                            val node = ModelNode(modelInstance = instance).apply {
                                                name = "ghost"
                                                position = Position(dx, dy, dz)
                                                scale = Scale(0.01f)
                                            }
                                            addChildNode(node)
                                            ghostNode = node
                                            ghostVisible = true

                                            // Chớp giật khi ma xuất hiện
                                            triggerScareFX(scope)

                                            // pop-in -> hold -> vanish
                                            launch {
                                                repeat(16) { i -> node.scale = Scale(0.01f + (i + 1) / 16f * 0.5f); delay(14) }
                                                delay(3000)
                                                repeat(12) { i -> node.scale = Scale((0.5f * (1f - (i + 1) / 12f)).coerceAtLeast(0.01f)); delay(12) }
                                                node.destroy()
                                                ghostNode = null
                                                ghostVisible = false
                                                coolingDown = true
                                                delay(3500)
                                                coolingDown = false
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }, modifier = Modifier.fillMaxSize())

        // TV static tổng hợp (dựa vào tối/omen/scare/glitch)
        val tvIntensity = (0.12f + 0.35f * darkness + 0.45f * omenAmp.value + 0.30f * glitchAmp.value + 0.25f * flicker.value)
            .coerceIn(0f, 1f)

        // Overlays
        HorrorFXOverlaySpooky(
            crt = fxCrt, vignette = fxVignette, grain = fxGrain,
            chromAb = fxChromAb, colorGrade = fxColorGrade, jitter = fxJitter,
            scanPhase = scan, pulse = pulse,
            scare = flicker.value, glitch = glitchAmp.value,
            darkness = darkness, omen = omenAmp.value,
            tvIntensity = tvIntensity, tvRoll = tvRoll, tvTear = tvTear
        )

        // Controls
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp)) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0x66000000))) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto Torch", color = Color.White)
                        val mm = recSec / 60; val ss = recSec % 60
                        Text("REC %02d:%02d".format(mm, ss), color = if (isRec) Color.Red else Color.White)
                        Button(onClick = { if (isRec) stopRecording() else startRecording() }) { Text(if (isRec) "Stop" else "Record") }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FxChip("CRT", fxCrt) { fxCrt = it }
                        FxChip("Vignette", fxVignette) { fxVignette = it }
                        FxChip("Grain", fxGrain) { fxGrain = it }
                        FxChip("ChromAb", fxChromAb) { fxChromAb = it }
                        FxChip("ColorGrade", fxColorGrade) { fxColorGrade = it }
                        FxChip("Jitter", fxJitter) { fxJitter = it }
                        FxChip("Ghost", fxGhost) { fxGhost = it }
                    }
                }
            }
        }
    }
}

// ========== Overlay xanh ám ảnh + adaptive noise + omen/scare + TV static ==========

@Composable
private fun HorrorFXOverlaySpooky(
    crt: Boolean,
    vignette: Boolean,
    grain: Boolean,
    chromAb: Boolean,
    colorGrade: Boolean,
    jitter: Boolean,
    scanPhase: Float,
    pulse: Float,
    scare: Float,
    glitch: Float,
    darkness: Float,   // 0..1 (tối)
    omen: Float,       // 0..1 (điềm báo)
    tvIntensity: Float,
    tvRoll: Float,
    tvTear: Float,
) {
    // Rung nhẹ; tăng khi glitch
    val jx = (sin(2 * PI * pulse).toFloat() * (if (jitter) 1.4f else 0f)) + (glitch * 3.2f)
    val jy = (sin(2 * PI * (pulse + 0.22f)).toFloat() * (if (jitter) 1.0f else 0f)) + (glitch * 2.0f)

    Box(
        Modifier.fillMaxSize().graphicsLayer {
            translationX = jx
            translationY = jy
            val s = 1f + glitch * 0.01f
            scaleX = s; scaleY = s
        }
    ) {
        if (crt) CRTScanLines(scanPhase)
        if (vignette) VignetteDarkGreenSoft()

        // Nhiễu TV thực sự (blocky + tear + roll)
        TVStaticLayer(intensity = tvIntensity, roll = tvRoll, tearPhase = tvTear)

        // Hạt thích ứng + sọc VHS (máy quay cũ)
        AdaptiveFilmGrain(darkness = darkness, omen = omen)
        ChromaticAberrationReactive(glitch = glitch + darkness * 0.35f + omen * 0.35f)
        if (colorGrade) ColorGradeDarkTeal()
        PulseHaloGreen(pulse)
        DarkNoiseBands(phase = scanPhase, darkness = darkness, omen = omen)

        if (scare > 0f) ScareFlashLayer(scare)
    }
}

@Composable
private fun CRTScanLines(phase: Float) { Canvas(Modifier.fillMaxSize()) {
    val spacing = 6f
    var y = -spacing + size.height * phase
    while (y < size.height + spacing) {
        drawLine(
            color = Color.White.copy(alpha = 0.06f),
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f, spacing))
        )
        y += spacing
    }
} }

@Composable
private fun VignetteDarkGreenSoft() { Canvas(Modifier.fillMaxSize()) {
    drawRect(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, Color(0xFF001A10).copy(alpha = 0.55f))
        ),
        size = size
    )
} }

@Composable
private fun TVStaticLayer(intensity: Float, roll: Float, tearPhase: Float) { Canvas(Modifier.fillMaxSize()) {
    if (intensity <= 0f) return@Canvas

    // Lưới blocky
    val rows = (70 + 120 * intensity).toInt()
    val cols = 64
    val rowH = size.height / rows
    val colW = size.width / cols
    val rnd = java.util.Random()
    val rollOffset = (roll * rows).toInt()

    for (r in 0 until rows) {
        val tear = (sin((r * 0.21f + tearPhase * 6.28f).toDouble()).toFloat()) * 6f * intensity
        for (c in 0 until cols) {
            val n = rnd.nextFloat()
            val a = (0.02f + 0.22f * intensity) * (0.6f + 0.4f * n)
            if (a < 0.01f) continue

            val isSpark = (n > 0.97f && intensity > 0.4f)
            val color = if (isSpark) Color(0xFFB9FFE6) else Color(0xFF00FFAA)

            val x = c * colW + tear
            val rr = (r + rollOffset) % rows
            val y = rr * rowH

            drawRect(
                color = color.copy(alpha = a),
                topLeft = Offset(x, y),
                size = Size(colW + 1f, rowH + 1f),
                blendMode = BlendMode.Screen
            )
        }
        // sync flutter line
        if (rnd.nextFloat() < (0.03f + 0.12f * intensity)) {
            val yMid = ((r + rollOffset) % rows + 0.5f) * rowH
            drawLine(
                color = Color(0xFFCCFFE6).copy(alpha = 0.04f + 0.12f * intensity),
                start = Offset(0f - 8f * intensity, yMid),
                end = Offset(size.width + 8f * intensity, yMid),
                strokeWidth = 1.2f + 0.8f * intensity
            )
        }
    }
} }

@Composable
private fun AdaptiveFilmGrain(darkness: Float, omen: Float) { Canvas(Modifier.fillMaxSize()) {
    val base = (size.width * size.height / 4800f).toInt()
    val count = (base * (1f + 2.4f * darkness + 0.8f * omen)).toInt().coerceAtMost(24000)
    val a = (0.03f + 0.05f * darkness + 0.06f * omen).coerceAtMost(0.16f)
    val rnd = java.util.Random()

    repeat(count) {
        val x = rnd.nextFloat() * size.width
        val y = rnd.nextFloat() * size.height
        val c = when (it % 5) {
            0 -> Color(0xFF33FFAA)
            1 -> Color(0xFF11CC88)
            else -> Color(0xFF00EE99)
        }
        drawPoints(listOf(Offset(x, y)), PointMode.Points, c.copy(alpha = a), strokeWidth = 1f)
    }

    val rainFactor = maxOf(0f, maxOf(darkness - 0.55f, omen - 0.3f))
    if (rainFactor > 0f) {
        val lines = (10 + 20 * rainFactor).toInt()
        repeat(lines) {
            val x = rnd.nextFloat() * size.width
            val len = (size.height * (0.18f + 0.55f * rnd.nextFloat()))
            drawLine(
                color = Color(0xFF00FFAA).copy(alpha = 0.04f + 0.14f * rainFactor),
                start = Offset(x, rnd.nextFloat() * (size.height - len)),
                end = Offset(x, rnd.nextFloat() * (size.height - len) + len),
                strokeWidth = 0.9f
            )
        }
    }
} }

@Composable
private fun DarkNoiseBands(phase: Float, darkness: Float, omen: Float) { Canvas(Modifier.fillMaxSize()) {
    val h = size.height
    val w = size.width
    val baseBands = 2
    val bands = (baseBands + (darkness * 4f) + (omen * 5f)).toInt().coerceAtMost(12)
    val bandH = h / (8f + 4f * darkness)
    val scroll = (phase * h) % bandH
    val alpha = (0.04f + 0.08f * darkness + 0.1f * omen).coerceAtMost(0.22f)

    for (i in 0 until bands) {
        val y = (i * 1.7f * bandH + scroll) % h
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF00FFAA).copy(alpha = 0f),
                    Color(0xFF00FFAA).copy(alpha = alpha),
                    Color(0xFF00FFAA).copy(alpha = 0f),
                ),
                startY = y - bandH * 0.5f,
                endY = y + bandH * 0.5f
            ),
            topLeft = Offset(0f, (y - bandH * 0.5f)),
            size = Size(w, bandH),
            blendMode = BlendMode.Screen
        )
    }
} }

@Composable
private fun ChromaticAberrationReactive(glitch: Float) { Canvas(Modifier.fillMaxSize()) {
    val shift = 4f + 8f * glitch
    drawRect(Color(0xFF00FF99).copy(alpha = 0.06f + 0.06f * glitch), topLeft = Offset( shift, 0f), size = size)
    drawRect(Color(0xFF00AA66).copy(alpha = 0.06f + 0.06f * glitch), topLeft = Offset(-shift, 0f), size = size)
} }

@Composable
private fun ColorGradeDarkTeal() { Canvas(Modifier.fillMaxSize()) {
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xAA003322), Color(0x9900110B))
        ),
        size = size,
        blendMode = BlendMode.Multiply
    )
    drawRect(
        color = Color(0x3322EEBB),
        size = size,
        blendMode = BlendMode.Multiply
    )
} }

@Composable
private fun PulseHaloGreen(pulse: Float) { Canvas(Modifier.fillMaxSize()) {
    val r = min(size.width, size.height) * (0.09f + 0.03f * sin(2 * PI * pulse).toFloat())
    drawCircle(
        color = Color(0xFF00FF99).copy(alpha = 0.20f),
        radius = r,
        center = Offset(size.width / 2f, size.height / 2f),
        style = Stroke(width = 3f)
    )
} }

@Composable
private fun ScareFlashLayer(scare: Float) { Canvas(Modifier.fillMaxSize()) {
    val a = (0.35f * scare).coerceIn(0f, 0.5f)
    drawRect(Color.White.copy(alpha = a * 0.35f), size = size, blendMode = BlendMode.Screen)
    drawRect(Color(0xFF00FFC6).copy(alpha = a * 0.65f), size = size, blendMode = BlendMode.Screen)
} }

@Composable
private fun FxChip(label: String, on: Boolean, set: (Boolean) -> Unit) {
    AssistChip(
        onClick = { set(!on) },
        label = { Text(label) },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = if (on) Color(0xFF1DE26E) else Color(0x33000000),
            labelColor = if (on) Color.Black else Color.White
        )
    )
}
*/
