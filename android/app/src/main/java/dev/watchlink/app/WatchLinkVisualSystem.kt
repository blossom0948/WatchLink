package dev.watchlink.app

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun WatchLinkGlassIconButton(
    backdrop: LayerBackdrop,
    glyph: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 430f),
        label = "glass-icon-press",
    )
    val haptics = LocalHapticFeedback.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .drawBackdrop(
                backdrop = backdrop,
                shape = { CircleShape },
                highlight = { Highlight.Ambient.copy(alpha = if (dark) 0.88f else 0.56f) },
                shadow = { Shadow(radius = 6.dp, color = Color.Black.copy(alpha = 0.20f)) },
                onDrawSurface = { drawRect(if (dark) Color(0xFF28282C).copy(alpha = 0.46f) else Color.White.copy(alpha = 0.52f)) },
                effects = {
                    blur(8.dp.toPx())
                    lens(refractionHeight = 5.dp.toPx(), refractionAmount = size.height * 0.34f,
                        depthEffect = true, chromaticAberration = false)
                },
            )
            .border(1.dp, Color.White.copy(alpha = if (dark) 0.34f else 0.66f), CircleShape)
            .semantics { contentDescription = description }
            .clickable(interactionSource = interaction, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, color = MaterialTheme.colorScheme.onBackground, fontSize = 21.sp,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun WatchLinkGlassCapsule(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    backdrop: LayerBackdrop = rememberLayerBackdrop(),
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && enabled) 0.975f else 1f,
        spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "glass-capsule-press",
    )
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptics = LocalHapticFeedback.current
    Box(modifier = modifier.heightIn(min = 50.dp)) {
        // A sibling capture surface supplies real pixels to the glass reader. It never contains the reader.
        Box(
            Modifier.matchParentSize()
                .clip(CircleShape)
                .background(if (dark) Color(0xFF24272A) else Color(0xFFE5ECEB))
                .layerBackdrop(backdrop)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.55f }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { CircleShape },
                    highlight = { Highlight.Ambient.copy(alpha = if (dark) 0.96f else 0.74f) },
                    shadow = { Shadow(radius = 5.dp, color = Color.Black.copy(alpha = 0.14f)) },
                    onDrawSurface = { drawRect(if (dark) Color(0xFF4A4B50).copy(0.42f) else Color.White.copy(0.74f)) },
                    effects = {
                        blur(9.dp.toPx())
                        lens(refractionHeight = 6.dp.toPx(), refractionAmount = size.height * 0.28f,
                            depthEffect = true, chromaticAberration = false)
                    },
                )
                .border(1.dp, Color.White.copy(alpha = if (dark) 0.31f else 0.80f), CircleShape)
                .clip(CircleShape)
                .clickable(enabled = enabled, interactionSource = interaction, indication = null) {
                    haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
                    onClick()
                }
                .padding(horizontal = 22.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text, color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun WatchLinkGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    description: String,
    leadingGlyph: String = "◖",
) {
    val normalized = value.coerceIn(0f, 1f)
    val backdrop = rememberLayerBackdrop()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val track = if (dark) Color(0xFF28282D) else Color(0xFFE3E5E8)
    val fill = if (dark) Color(0xFFE8EBEA) else Color(0xFF4A5553)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(normalized, 0f..1f)
                setProgress { target ->
                    onValueChange(target.coerceIn(0f, 1f))
                    onValueChangeFinished()
                    true
                }
            }
            .pointerInput(onValueChange, onValueChangeFinished) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val widthPx = size.width.coerceAtLeast(1).toFloat()
                    onValueChange((down.position.x / widthPx).coerceIn(0f, 1f))
                    var lastX = down.position.x
                    var dragging = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val delta = change.positionChange().x
                        if (kotlin.math.abs(delta) > 0.5f) {
                            dragging = true
                            lastX = change.position.x
                            onValueChange((lastX / widthPx).coerceIn(0f, 1f))
                            change.consume()
                        }
                    }
                    if (dragging || down.pressed) onValueChangeFinished()
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val progress = normalized
        val thumbX = (maxWidth - 34.dp).coerceAtLeast(0.dp) * progress
        Box(Modifier.matchParentSize()) {
            Canvas(Modifier.matchParentSize().layerBackdrop(backdrop)) {
                val radius = size.height / 2f
                drawRoundRect(track, cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
                val activeWidth = (size.width * progress).coerceIn(0f, size.width)
                if (activeWidth > 0f) {
                    drawRoundRect(fill, size = androidx.compose.ui.geometry.Size(activeWidth, size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius))
                }
            }
            Text(leadingGlyph, modifier = Modifier.align(Alignment.CenterStart).padding(start = 17.dp),
                color = if (progress > 0.25f) (if (dark) Color(0xFF151719) else Color.White) else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 19.sp, fontWeight = FontWeight.Medium)
            Box(
                Modifier
                    .offset(x = thumbX)
                    .size(34.dp)
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { CircleShape },
                        highlight = { Highlight.Ambient.copy(alpha = 0.95f) },
                        shadow = { Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.20f)) },
                        onDrawSurface = { drawRect(Color.White.copy(alpha = 0.54f)) },
                        effects = {
                            blur(5.dp.toPx())
                            lens(refractionHeight = 5.dp.toPx(), refractionAmount = size.height * 0.32f,
                                depthEffect = true, chromaticAberration = false)
                        },
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.78f), CircleShape)
                    .align(Alignment.CenterStart)
            )
        }
    }
}

@Composable
internal fun WatchLinkToggle(
    title: String,
    description: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val thumbX by animateFloatAsState(if (checked) 1f else 0f,
        spring(dampingRatio = 0.72f, stiffness = 560f), label = "switch-thumb")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(16.dp))
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface)
            description?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.size(50.dp, 30.dp)
                .clip(CircleShape)
                .background(track.copy(alpha = if (checked) 1f else 0.80f))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f), CircleShape),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = (thumbX * 20f).dp + 3.dp)
                    .size(24.dp)
                    .shadowlessCircle(),
            )
        }
    }
}

private fun Modifier.shadowlessCircle(): Modifier =
    this.clip(CircleShape).background(Color.White).border(0.6.dp, Color.Black.copy(alpha = 0.06f), CircleShape)

@Composable
internal fun WatchBatteryRing(
    level: Int?,
    charging: Boolean?,
    sampleAt: Long?,
    modifier: Modifier = Modifier,
    diameter: androidx.compose.ui.unit.Dp = 44.dp,
) {
    val freshLevel = level?.takeIf { it in 0..100 && sampleAt != null && System.currentTimeMillis() - sampleAt <= 15 * 60_000L }
    val target = freshLevel?.div(100f) ?: 0f
    val animated by animateFloatAsState(target, animationSpec = tween(220), label = "watch-battery-ring")
    val color = when {
        freshLevel == null -> MaterialTheme.colorScheme.outline.copy(alpha = 0.56f)
        freshLevel <= 20 -> Color(0xFFFF453A)
        else -> Color(0xFF32CD65)
    }
    Box(
        modifier = modifier.size(diameter).semantics {
            contentDescription = freshLevel?.let { "워치 배터리 $it percent${if (charging == true) ", 충전 중" else ""}" }
                ?: "워치 배터리 확인 불가"
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 3.dp.toPx()
            val inset = stroke / 2f
            drawArc(color.copy(alpha = 0.20f), -90f, 360f, false,
                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                style = Stroke(stroke, cap = StrokeCap.Round))
            if (freshLevel != null && animated > 0f) {
                drawArc(color, -90f, 359.5f * animated, false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Text(freshLevel?.let { "$it" } ?: "—", color = Color.White.copy(alpha = if (freshLevel == null) 0.64f else 0.96f),
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun WatchArtwork(
    faceBitmap: Bitmap?,
    crop: FaceCrop,
    modifier: Modifier = Modifier,
    showWatchLinkFace: Boolean = true,
) {
    BoxWithConstraints(modifier = modifier) {
        val aspect = 1199f / 1312f
        val artWidth = minOf(maxWidth, maxHeight * aspect)
        val artHeight = artWidth / aspect
        Box(Modifier.size(artWidth, artHeight).align(Alignment.Center)) {
            Image(
                painter = painterResource(R.drawable.watch_s7_41_al_starlight),
                contentDescription = "투명 배경의 Apple Watch Series 7 41mm 스타라이트 알루미늄 외형 렌더",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds,
            )
            val maskX = artWidth * 0.274f
            val maskY = artHeight * 0.260f
            val maskWidth = artWidth * 0.460f
            val maskHeight = artHeight * 0.478f
            Box(
                Modifier
                    .offset(x = maskX, y = maskY)
                    .size(maskWidth, maskHeight)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF050609)),
            ) {
                AnimatedContent(
                    targetState = faceBitmap,
                    transitionSpec = { fadeIn(tween(190)) togetherWith fadeOut(tween(130)) },
                    label = "watch-face-preview-crossfade",
                ) { selectedFace ->
                    if (selectedFace != null) {
                        val safeCrop = crop.normalized()
                        Image(
                            bitmap = selectedFace.asImageBitmap(),
                            contentDescription = "마지막으로 직접 가져온 워치 페이스 스크린샷 미리보기",
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                scaleX = safeCrop.zoom
                                scaleY = safeCrop.zoom
                                translationX = safeCrop.offsetX * size.width
                                translationY = safeCrop.offsetY * size.height
                            },
                            contentScale = ContentScale.Crop,
                        )
                    } else if (showWatchLinkFace) {
                        WatchLinkFacePreview()
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchLinkFacePreview() {
    var now by remember { mutableStateOf(java.time.LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = java.time.LocalDateTime.now()
            delay(1_000)
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF060A0D)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(now.format(java.time.format.DateTimeFormatter.ofPattern("EEE · MMM d", java.util.Locale.US)).uppercase(),
                color = Color(0xFF92E5D5), fontSize = 9.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.7.sp)
            Text(now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Light, letterSpacing = (-1.5).sp)
            Text("WATCHLINK", color = Color.White.copy(alpha = 0.62f), fontSize = 7.sp, letterSpacing = 1.7.sp)
        }
    }
}
