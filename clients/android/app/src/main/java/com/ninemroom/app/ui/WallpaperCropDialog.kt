package com.ninemroom.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private class WallpaperCropState {
    var viewport by mutableStateOf(IntSize.Zero)
    var zoom by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
}

private enum class WallpaperAspect(val label: String) {
    Screen("跟随屏幕"),
    Portrait916("9:16"),
    Landscape169("16:9"),
    Classic43("4:3"),
    Original("原图比例"),
}

@Composable
fun WallpaperCropDialog(
    uri: Uri,
    title: String = "裁剪背景图片",
    preferLandscape: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (Bitmap) -> Unit,
    onUseOriginal: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val screenRatio = remember(config.screenWidthDp, config.screenHeightDp) {
        val w = config.screenWidthDp.coerceAtLeast(1).toFloat()
        val h = config.screenHeightDp.coerceAtLeast(1).toFloat()
        (w / h).coerceIn(0.4f, 2.5f)
    }

    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(uri) { mutableStateOf(true) }
    var loadError by remember(uri) { mutableStateOf<String?>(null) }
    var selectedAspect by remember(uri, preferLandscape) {
        mutableStateOf(if (preferLandscape) WallpaperAspect.Landscape169 else WallpaperAspect.Screen)
    }
    val cropState = remember(bitmap, selectedAspect) { WallpaperCropState() }

    LaunchedEffect(uri) {
        loading = true
        loadError = null
        bitmap = withContext(Dispatchers.IO) { decodeWallpaperBitmap(context, uri) }
        loading = false
        if (bitmap == null) {
            loadError = "无法读取这张图片，请换一张"
        }
    }

    val aspectRatio = remember(selectedAspect, screenRatio, bitmap) {
        when (selectedAspect) {
            WallpaperAspect.Screen -> screenRatio
            WallpaperAspect.Portrait916 -> 9f / 16f
            WallpaperAspect.Landscape169 -> 16f / 9f
            WallpaperAspect.Classic43 -> 4f / 3f
            WallpaperAspect.Original -> {
                val bmp = bitmap
                if (bmp != null && bmp.height > 0) {
                    (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.4f, 2.5f)
                } else {
                    screenRatio
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(color = Color.Black, modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "取消",
                            tint = Color.White,
                        )
                    }
                }

                // 裁剪比例切换条
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WallpaperAspect.entries.forEach { aspect ->
                        val active = selectedAspect == aspect
                        Surface(
                            onClick = { selectedAspect = aspect },
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.White.copy(alpha = 0.12f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.25f),
                            ),
                        ) {
                            Text(
                                aspect.label,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        loading -> CircularProgressIndicator(color = Color.White)
                        bitmap == null -> Text(
                            loadError ?: "无法读取图片",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        else -> WallpaperCropViewport(
                            bitmap = bitmap!!,
                            aspectRatio = aspectRatio,
                            state = cropState,
                        )
                    }
                }

                Text(
                    "双指缩放，单指拖动调整构图",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("取消", color = Color.White.copy(alpha = 0.85f))
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onUseOriginal != null) {
                            TextButton(onClick = onUseOriginal) {
                                Text("使用原图", color = Color.White.copy(alpha = 0.9f))
                            }
                        }
                        val current = bitmap
                        Button(
                            enabled = current != null,
                            onClick = {
                                if (current != null) {
                                    cropWallpaper(current, cropState)?.let(onConfirm)
                                }
                            },
                        ) {
                            Text("应用裁剪")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WallpaperCropViewport(
    bitmap: Bitmap,
    aspectRatio: Float,
    state: WallpaperCropState,
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val availW = maxWidth
        val availH = maxHeight
        val (frameW, frameH) = if (availW / availH >= aspectRatio) {
            (availH * aspectRatio) to availH
        } else {
            availW to (availW / aspectRatio)
        }
        val baseScale = wallpaperBaseScale(bitmap, state.viewport)

        fun clampOffset(candidate: Offset, scale: Float): Offset {
            val maxX = ((bitmap.width * scale - state.viewport.width) / 2f).coerceAtLeast(0f)
            val maxY = ((bitmap.height * scale - state.viewport.height) / 2f).coerceAtLeast(0f)
            return Offset(
                candidate.x.coerceIn(-maxX, maxX),
                candidate.y.coerceIn(-maxY, maxY),
            )
        }

        Box(
            modifier = Modifier
                .size(width = frameW, height = frameH)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF121318))
                .onSizeChanged { state.viewport = it }
                .pointerInput(bitmap, state.viewport, aspectRatio) {
                    detectTransformGestures { centroid, pan, gestureZoom, _ ->
                        if (state.viewport.width <= 0 || state.viewport.height <= 0) return@detectTransformGestures
                        val oldScale = baseScale * state.zoom
                        val newZoom = (state.zoom * gestureZoom).coerceIn(1f, 5f)
                        val newScale = baseScale * newZoom
                        val center = Offset(state.viewport.width / 2f, state.viewport.height / 2f)
                        val focal = centroid - center
                        val candidate = state.offset + pan + focal * (1f - newScale / oldScale)
                        state.zoom = newZoom
                        state.offset = clampOffset(candidate, newScale)
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                if (state.viewport.width <= 0 || state.viewport.height <= 0) return@Canvas
                val scale = baseScale * state.zoom
                val drawWidth = (bitmap.width * scale).roundToInt()
                val drawHeight = (bitmap.height * scale).roundToInt()
                val left = (size.width / 2f + state.offset.x - drawWidth / 2f).roundToInt()
                val top = (size.height / 2f + state.offset.y - drawHeight / 2f).roundToInt()
                drawImage(
                    image = imageBitmap,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(bitmap.width, bitmap.height),
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(drawWidth, drawHeight),
                )
                drawWallpaperGrid(size)
                drawRect(
                    color = Color.White.copy(alpha = 0.88f),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }
        }
    }
}

private fun DrawScope.drawWallpaperGrid(size: Size) {
    val color = Color.White.copy(alpha = 0.28f)
    for (i in 1..2) {
        val x = size.width * i / 3f
        val y = size.height * i / 3f
        drawLine(color, Offset(x, 0f), Offset(x, size.height), 1f)
        drawLine(color, Offset(0f, y), Offset(size.width, y), 1f)
    }
}

private fun wallpaperBaseScale(bitmap: Bitmap, viewport: IntSize): Float {
    if (viewport.width <= 0 || viewport.height <= 0) return 1f
    return max(
        viewport.width.toFloat() / bitmap.width,
        viewport.height.toFloat() / bitmap.height,
    )
}

private fun cropWallpaper(bitmap: Bitmap, state: WallpaperCropState): Bitmap? {
    val viewport = state.viewport
    val scale = wallpaperBaseScale(bitmap, viewport) * state.zoom
    if (viewport.width <= 0 || viewport.height <= 0 || scale <= 0f) return null

    val cropW = (viewport.width / scale).roundToInt().coerceIn(1, bitmap.width)
    val cropH = (viewport.height / scale).roundToInt().coerceIn(1, bitmap.height)
    val left = ((bitmap.width - cropW) / 2f - state.offset.x / scale)
        .roundToInt()
        .coerceIn(0, bitmap.width - cropW)
    val top = ((bitmap.height - cropH) / 2f - state.offset.y / scale)
        .roundToInt()
        .coerceIn(0, bitmap.height - cropH)

    return runCatching {
        val cropped = Bitmap.createBitmap(bitmap, left, top, cropW, cropH)
        val maxEdge = 1920
        val longest = max(cropped.width, cropped.height)
        if (longest > maxEdge) {
            val down = maxEdge.toFloat() / longest.toFloat()
            val scaled = Bitmap.createScaledBitmap(
                cropped,
                (cropped.width * down).roundToInt().coerceAtLeast(1),
                (cropped.height * down).roundToInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== cropped) cropped.recycle()
            scaled
        } else {
            cropped
        }
    }.getOrNull()
}

private fun decodeWallpaperBitmap(context: Context, uri: Uri): Bitmap? {
    return try {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val maxDim = 2400
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxDim) {
            sample *= 2
        }
        val source = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null

        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        }
        if (matrix.isIdentity) {
            source
        } else {
            val oriented = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
            if (oriented !== source) source.recycle()
            oriented
        }
    } catch (_: Exception) {
        null
    }
}
