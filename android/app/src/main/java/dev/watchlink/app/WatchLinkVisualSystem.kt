package dev.watchlink.app

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.snap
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalDensity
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
import com.kyant.backdrop.shadow.InnerShadow
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
private fun watchLinkMotionEnabled(): Boolean = remember { android.animation.ValueAnimator.areAnimatorsEnabled() }

@Composable
internal fun WatchLinkGlassIconButton(
    backdrop: LayerBackdrop,
    iconResource: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isIosWatchLinkAppearance()) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = modifier.size(WatchLinkDesignTokens.HeaderButtonSize)
                .semantics { contentDescription = description },
        ) {
            Icon(painter = painterResource(iconResource), contentDescription = null, modifier = Modifier.size(21.dp))
        }
        return
    }
    val motionEnabled = watchLinkMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = if (motionEnabled) spring(dampingRatio = 0.72f, stiffness = 430f) else snap(),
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
        Icon(
            painter = painterResource(iconResource),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.size(21.dp),
        )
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
    if (!isIosWatchLinkAppearance()) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier.heightIn(min = 48.dp),
            shape = RoundedCornerShape(18.dp),
        ) {
            Text(text, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
        return
    }
    val motionEnabled = watchLinkMotionEnabled()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && enabled) 1.02f else 1f,
        if (motionEnabled) spring(dampingRatio = 0.78f, stiffness = 460f) else snap(),
        label = "glass-capsule-press",
    )
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(WatchLinkDesignTokens.ControlCornerRadius)
    Box(modifier = modifier.heightIn(min = WatchLinkDesignTokens.ControlMinimumHeight)) {
        // A sibling capture surface supplies real pixels to the glass reader. It never contains the reader.
        Box(
            Modifier.matchParentSize()
                .clip(shape)
                .background(if (dark) Color(0xFF24272A) else Color(0xFFE5ECEB))
                .layerBackdrop(backdrop)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WatchLinkDesignTokens.ControlMinimumHeight)
                .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.55f }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    highlight = { Highlight.Ambient.copy(alpha = if (dark) 0.96f else 0.74f) },
                    shadow = { Shadow(radius = 5.dp, color = Color.Black.copy(alpha = 0.14f)) },
                    onDrawSurface = { drawRect(if (dark) Color(0xFF4A4B50).copy(0.42f) else Color.White.copy(0.74f)) },
                    effects = {
                        blur(2.dp.toPx())
                        lens(refractionHeight = 12.dp.toPx(), refractionAmount = 24.dp.toPx(),
                            depthEffect = true, chromaticAberration = true)
                    },
                )
                .border(1.dp, Color.White.copy(alpha = if (dark) 0.31f else 0.80f), shape)
                .clip(shape)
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
    leadingGlyph: String = "−",
    trailingGlyph: String = "+",
    tickFractions: List<Float> = emptyList(),
) {
    if (!isIosWatchLinkAppearance()) {
        Slider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            modifier = modifier.semantics { contentDescription = description },
        )
        return
    }
    val motionEnabled = watchLinkMotionEnabled()
    val normalized = value.coerceIn(0f, 1f)
    var dragFraction by remember { mutableFloatStateOf(normalized) }
    var lastTickFraction by remember { mutableFloatStateOf(normalized) }
    var isDragging by remember { mutableStateOf(false) }
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val haptics = LocalHapticFeedback.current
    val restingProgress by animateFloatAsState(
        targetValue = normalized,
        animationSpec = if (motionEnabled) tween(90) else snap(),
        label = "echo-slider-progress",
    )
    val progress = if (isDragging) dragFraction else restingProgress
    val thumbScale by animateFloatAsState(
        targetValue = if (isDragging) 1.08f else 1f,
        animationSpec = if (motionEnabled) spring(dampingRatio = 0.68f, stiffness = 520f) else snap(),
        label = "echo-slider-thumb-scale",
    )
    val backdrop = rememberLayerBackdrop()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val surface = if (dark) Color(0xFF1C1C1E) else Color.White
    val track = if (dark) Color(0xFF787880).copy(alpha = 0.36f) else Color(0xFF787878).copy(alpha = 0.20f)
    val fill = MaterialTheme.colorScheme.primary
    val thumbWidthPx = with(LocalDensity.current) { WatchLinkDesignTokens.SliderThumbWidth.toPx() }
    val shape = RoundedCornerShape(WatchLinkDesignTokens.ControlCornerRadius)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(surface)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                setProgress { target ->
                    onValueChange(target.coerceIn(0f, 1f))
                    onValueChangeFinished()
                    true
                }
            }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                leadingGlyph,
                Modifier.padding(horizontal = 12.dp),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
            )
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .pointerInput(thumbWidthPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val travel = (size.width - thumbWidthPx).coerceAtLeast(1f)
                            fun fractionAt(x: Float): Float = ((x - thumbWidthPx / 2f) / travel).coerceIn(0f, 1f)
                            fun crossedTick(from: Float, to: Float): Boolean = tickFractions.any { tick ->
                                if (to >= from) tick > from && tick <= to else tick < from && tick >= to
                            }
                            dragFraction = fractionAt(down.position.x)
                            if (crossedTick(normalized, dragFraction)) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            lastTickFraction = dragFraction
                            isDragging = true
                            latestOnValueChange(dragFraction)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                if (kotlin.math.abs(change.positionChange().x) > 0.5f) {
                                    val nextFraction = fractionAt(change.position.x)
                                    if (crossedTick(lastTickFraction, nextFraction)) {
                                        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    }
                                    lastTickFraction = nextFraction
                                    dragFraction = nextFraction
                                    latestOnValueChange(dragFraction)
                                    change.consume()
                                }
                            }
                            isDragging = false
                            latestOnValueChangeFinished()
                        }
                    }
                    .semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                val thumbTravel = (maxWidth - WatchLinkDesignTokens.SliderThumbWidth).coerceAtLeast(0.dp)
                Canvas(Modifier.fillMaxWidth().height(44.dp).layerBackdrop(backdrop)) {
                    val thumbRadius = WatchLinkDesignTokens.SliderThumbWidth.toPx() / 2f
                    val left = thumbRadius
                    val right = (size.width - thumbRadius).coerceAtLeast(left)
                    val trackWidth = right - left
                    val trackHeightPx = WatchLinkDesignTokens.SliderTrackHeight.toPx()
                    val top = (size.height - trackHeightPx) / 2f
                    val corner = androidx.compose.ui.geometry.CornerRadius(trackHeightPx / 2f)
                    drawRoundRect(
                        track,
                        topLeft = androidx.compose.ui.geometry.Offset(left, top),
                        size = androidx.compose.ui.geometry.Size(trackWidth, trackHeightPx),
                        cornerRadius = corner,
                    )
                    if (progress > 0f) {
                        drawRoundRect(
                            fill,
                            topLeft = androidx.compose.ui.geometry.Offset(left, top),
                            size = androidx.compose.ui.geometry.Size(trackWidth * progress, trackHeightPx),
                            cornerRadius = corner,
                        )
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = thumbTravel * progress)
                        .size(WatchLinkDesignTokens.SliderThumbWidth, WatchLinkDesignTokens.SliderThumbHeight)
                        .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale }
                        .drawBackdrop(
                            backdrop = backdrop,
                            shape = { RoundedCornerShape(WatchLinkDesignTokens.ControlCornerRadius) },
                            highlight = { Highlight.Ambient.copy(alpha = if (isDragging) 1f else 0.74f) },
                            shadow = { Shadow(radius = 4.dp, color = Color.Black.copy(alpha = 0.08f)) },
                            innerShadow = { InnerShadow(radius = 4.dp, alpha = if (isDragging) 0.14f else 0.05f) },
                            onDrawSurface = { drawRect(Color.White.copy(alpha = if (dark) 0.86f else 0.96f)) },
                            effects = {
                                blur(8.dp.toPx() * if (isDragging) 0.25f else 0.75f)
                                lens(
                                    refractionHeight = 6.dp.toPx() * if (isDragging) 1f else 0.35f,
                                    refractionAmount = size.height / 2f * if (isDragging) 1f else 0.35f,
                                    depthEffect = true,
                                    chromaticAberration = true,
                                )
                            },
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.82f), RoundedCornerShape(WatchLinkDesignTokens.ControlCornerRadius))
                        .align(Alignment.CenterStart)
                )
            }
            Text(
                trailingGlyph,
                Modifier.padding(horizontal = 12.dp),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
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
    insetPadding: androidx.compose.ui.unit.Dp = 16.dp,
    modifier: Modifier = Modifier,
) {
    if (!isIosWatchLinkAppearance()) {
        Row(
            modifier = modifier.fillMaxWidth().heightIn(min = 58.dp)
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                .padding(horizontal = insetPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                description?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2)
                }
            }
            Spacer(Modifier.width(WatchLinkDesignTokens.ControlColumnGap))
            Switch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
        return
    }
    val track = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val motionEnabled = watchLinkMotionEnabled()
    val thumbX by animateFloatAsState(if (checked) 1f else 0f,
        if (motionEnabled) spring(dampingRatio = 0.72f, stiffness = 560f) else snap(), label = "switch-thumb")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = WatchLinkDesignTokens.GroupRowMinimumHeight)
            .clip(RoundedCornerShape(16.dp))
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = insetPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
            description?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2)
            }
        }
        Spacer(Modifier.width(WatchLinkDesignTokens.ControlColumnGap))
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
    val motionEnabled = watchLinkMotionEnabled()
    var freshnessNowMs by remember(sampleAt) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sampleAt) {
        while (sampleAt != null) {
            kotlinx.coroutines.delay(60_000L)
            freshnessNowMs = System.currentTimeMillis()
        }
    }
    val freshLevel = level?.takeIf {
        it in 0..100 && BatteryFreshnessPolicy.isFresh(sampleAt, freshnessNowMs)
    }
    val target = freshLevel?.div(100f) ?: 0f
    val animated by animateFloatAsState(target, animationSpec = tween(if (motionEnabled) 220 else 0), label = "watch-battery-ring")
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
        Text(freshLevel?.let { "$it" } ?: "—", color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (freshLevel == null) 0.62f else 0.96f),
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
    val motionEnabled = watchLinkMotionEnabled()
    BoxWithConstraints(modifier = modifier) {
        val aspect = 1199f / 1312f
        val artWidth = minOf(maxWidth, maxHeight * aspect)
        val artHeight = artWidth / aspect
        Box(Modifier.size(artWidth, artHeight).align(Alignment.Center)) {
            Image(
                painter = painterResource(R.drawable.watch_s7_41_al_starlight),
                contentDescription = "투명 배경의 Apple Watch Series 7 41mm 스타라이트 알루미늄 외형 렌더",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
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
                    transitionSpec = {
                        fadeIn(tween(if (motionEnabled) 190 else 0)) togetherWith
                            fadeOut(tween(if (motionEnabled) 130 else 0))
                    },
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
