package app.swaga.browser.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
fun WallpaperCropDialog(uri: Uri, onDismiss: () -> Unit, onApply: (Uri) -> Unit) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
        }
    }
    var zoom by remember(uri) { mutableFloatStateOf(1f) }
    var ratioIndex by remember(uri) { mutableIntStateOf(0) }
    var panX by remember(uri) { mutableFloatStateOf(0f) }
    var panY by remember(uri) { mutableFloatStateOf(0f) }
    val ratios = listOf(9f / 16f, 1f, 16f / 9f)
    val labels = listOf("Экран", "Квадрат", "Широкий")
    val targetRatio = ratios[ratioIndex]
    val colors = MaterialTheme.colorScheme

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).widthIn(max = 520.dp),
            shape = RoundedCornerShape(28.dp),
            color = colors.surface,
            tonalElevation = 8.dp,
        ) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Редактор обоев", style = MaterialTheme.typography.titleLarge)
                        Text("Перетаскивай фото, меняй масштаб и формат", color = colors.onSurfaceVariant, fontSize = 12.sp)
                    }
                    TextButton(onClick = {
                        zoom = 1f
                        panX = 0f
                        panY = 0f
                    }) { Text("Сбросить") }
                }

                if (bitmap != null) {
                    Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                        BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                            val previewWidth = minOf(maxWidth, 300.dp * targetRatio)
                            val previewHeight = previewWidth / targetRatio
                            Box(
                                Modifier.width(previewWidth).height(previewHeight)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.Black)
                                    .pointerInput(zoom, ratioIndex) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            val maxX = (size.width * (zoom - 1f) / 2f).coerceAtLeast(1f)
                                            val maxY = (size.height * (zoom - 1f) / 2f).coerceAtLeast(1f)
                                            panX = (panX + dragAmount.x / maxX).coerceIn(-1f, 1f)
                                            panY = (panY + dragAmount.y / maxY).coerceIn(-1f, 1f)
                                        }
                                    },
                            ) {
                                Image(
                                    bitmap!!.asImageBitmap(),
                                    contentDescription = "Предпросмотр обоев. Перетаскивай изображение для кадрирования",
                                    modifier = Modifier.fillMaxSize().graphicsLayer {
                                        scaleX = zoom
                                        scaleY = zoom
                                        translationX = panX * size.width * (zoom - 1f) / 2f
                                        translationY = panY * size.height * (zoom - 1f) / 2f
                                    },
                                    contentScale = ContentScale.Crop,
                                )
                                Box(Modifier.fillMaxWidth().height(1.dp).align(Alignment.Center).background(Color.White.copy(alpha = 0.42f)))
                                Box(Modifier.fillMaxHeight().width(1.dp).align(Alignment.Center).background(Color.White.copy(alpha = 0.42f)))
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Масштаб", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                            Text("${(zoom * 100).toInt()}%", color = colors.onSurfaceVariant, fontSize = 12.sp)
                        }
                        Slider(value = zoom, onValueChange = { zoom = it }, valueRange = 1f..2.5f)
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("Формат кадра", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            labels.forEachIndexed { index, label ->
                                FilterChip(
                                    selected = ratioIndex == index,
                                    onClick = {
                                        ratioIndex = index
                                        panX = 0f
                                        panY = 0f
                                    },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                    Text("Подсказка: двигай изображение пальцем внутри рамки. Белые линии показывают центр кадра.", color = colors.onSurfaceVariant, fontSize = 11.sp)
                } else {
                    Text("Не удалось открыть изображение. Выбери другое фото из галереи.", color = colors.error)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Отмена") }
                    Button(
                        enabled = bitmap != null,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val src = bitmap ?: return@Button
                            var cropW = src.width.toFloat()
                            var cropH = src.height.toFloat()
                            if (cropW / cropH > targetRatio) cropW = cropH * targetRatio
                            else cropH = cropW / targetRatio
                            cropW = (cropW / zoom).coerceAtLeast(1f)
                            cropH = (cropH / zoom).coerceAtLeast(1f)
                            val maxLeft = ((src.width - cropW) / 2f).coerceAtLeast(0f)
                            val maxTop = ((src.height - cropH) / 2f).coerceAtLeast(0f)
                            val centerX = src.width / 2f - panX * maxLeft
                            val centerY = src.height / 2f - panY * maxTop
                            val left = (centerX - cropW / 2f).toInt().coerceIn(0, (src.width - 1).coerceAtLeast(0))
                            val top = (centerY - cropH / 2f).toInt().coerceIn(0, (src.height - 1).coerceAtLeast(0))
                            val right = (left + cropW.toInt()).coerceIn(left + 1, src.width)
                            val bottom = (top + cropH.toInt()).coerceIn(top + 1, src.height)
                            val outW = 1080
                            val outH = (outW / targetRatio).toInt().coerceAtLeast(1)
                            val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                            Canvas(output).drawBitmap(src, Rect(left, top, right, bottom), Rect(0, 0, outW, outH), Paint(Paint.FILTER_BITMAP_FLAG))
                            val file = File(context.filesDir, "swaga_wallpaper_crop.jpg")
                            FileOutputStream(file).use { output.compress(Bitmap.CompressFormat.JPEG, 94, it) }
                            output.recycle()
                            onApply(Uri.fromFile(file))
                        },
                        colors = ButtonDefaults.buttonColors(),
                    ) { Text("Применить") }
                }
            }
        }
    }
}
