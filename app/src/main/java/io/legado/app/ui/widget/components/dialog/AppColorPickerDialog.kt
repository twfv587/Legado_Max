package io.legado.app.ui.widget.components.dialog

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.legado.app.lib.theme.eInkGrayscale
import kotlin.math.roundToInt

/**
 * 全工程统一调色板（替代旧 RGB 滑杆/预置圆点等杂乱取色入口）：
 * HSV 色盘（横=饱和度，纵=明度）+ 右侧色相条 + 旧色→新色对比 +
 * 色值输入 + 预置颜色 + 确认/取消。静态渐变绘制，无实时模糊。
 *
 * @param initialColor 初始颜色（ARGB Int，透明度保留但色盘只调 RGB）
 * @param showAlpha 是否显示透明度滑杆（材质自定义颜色需要）
 * @param onConfirm 确认回调，返回 ARGB Int
 */
@Composable
fun AppColorPickerDialog(
    initialColor: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
    title: String = "选择颜色",
    showAlpha: Boolean = false,
) {
    val initialHsv = remember(initialColor) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor, it) }
    }
    var hue by remember(initialColor) { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember(initialColor) { mutableFloatStateOf(initialHsv[1]) }
    var value by remember(initialColor) { mutableFloatStateOf(initialHsv[2]) }
    var alpha by remember(initialColor) {
        mutableFloatStateOf(android.graphics.Color.alpha(initialColor) / 255f)
    }
    var showPresets by remember { mutableStateOf(false) }
    var hexText by remember(initialColor) { mutableStateOf(hexOf(initialColor)) }
    var hexFocused by remember { mutableStateOf(false) }

    fun currentColor(): Int {
        val rgb = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, value))
        val a = if (showAlpha) (alpha * 255).roundToInt().coerceIn(0, 255)
        else android.graphics.Color.alpha(initialColor)
        return (a shl 24) or (rgb and 0x00FFFFFF)
    }

    fun syncHex() {
        if (!hexFocused) hexText = hexOf(currentColor())
    }

    fun applyColor(color: Int) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(color, hsv)
        // 灰/黑白色相无定义，保留当前色相避免色盘跳变
        if (hsv[1] > 0.01f && hsv[2] > 0.01f) hue = hsv[0]
        saturation = hsv[1]
        value = hsv[2]
        if (showAlpha) alpha = android.graphics.Color.alpha(color) / 255f
        hexText = hexOf(color)
    }

    val pureHue = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    val newColor = currentColor()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        AppGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .eInkGrayscale(),
            shape = RoundedCornerShape(22.dp),
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(14.dp))

                Row(modifier = Modifier.fillMaxWidth().height(240.dp)) {
                    // HSV 色盘
                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    saturation = (offset.x / size.width).coerceIn(0f, 1f)
                                    value = (1f - offset.y / size.height).coerceIn(0f, 1f)
                                    syncHex()
                                }
                            }
                            .pointerInput(Unit) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    saturation = (change.position.x / size.width).coerceIn(0f, 1f)
                                    value = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                                    syncHex()
                                }
                            },
                    ) {
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.White, pureHue),
                            ),
                        )
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                            ),
                        )
                        val cx = saturation * size.width
                        val cy = (1f - value) * size.height
                        drawCircle(
                            color = Color.White,
                            radius = 9.dp.toPx(),
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                        drawCircle(
                            color = Color.Black.copy(alpha = 0.35f),
                            radius = 9.dp.toPx(),
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    // 色相条
                    Canvas(
                        modifier = Modifier
                            .width(26.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    hue = (offset.y / size.height).coerceIn(0f, 1f) * 360f
                                    syncHex()
                                }
                            }
                            .pointerInput(Unit) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    hue = (change.position.y / size.height)
                                        .coerceIn(0f, 1f) * 360f
                                    syncHex()
                                }
                            },
                    ) {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFFFF0000), Color(0xFFFFFF00),
                                    Color(0xFF00FF00), Color(0xFF00FFFF),
                                    Color(0xFF0000FF), Color(0xFFFF00FF),
                                    Color(0xFFFF0000),
                                ),
                            ),
                        )
                        val y = hue / 360f * size.height
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(0f, y - 2.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(size.width, 4.dp.toPx()),
                        )
                        drawRect(
                            color = Color.Black.copy(alpha = 0.35f),
                            topLeft = Offset(0f, y - 2.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(size.width, 4.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                }

                if (showAlpha) {
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("透明度", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(10.dp))
                        androidx.compose.material3.Slider(
                            value = alpha,
                            onValueChange = { alpha = it; syncHex() },
                            valueRange = 0f..1f,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${(alpha * 100).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                // 旧色 → 新色 + 色值输入
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(width = 52.dp, height = 36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(initialColor))
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(6.dp),
                            )
                            .clickable { applyColor(initialColor) },
                    )
                    Text(
                        "→",
                        modifier = Modifier.padding(horizontal = 8.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 52.dp, height = 36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(newColor))
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(6.dp),
                            ),
                    )
                    Spacer(Modifier.weight(1f))
                    Text("#", style = MaterialTheme.typography.bodyLarge)
                    BasicTextField(
                        value = hexText,
                        onValueChange = { input ->
                            val cleaned = input.filter { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }
                                .take(8).uppercase()
                            hexText = cleaned
                            parseHex(cleaned)?.let { applyColor(it) }
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                        ),
                        modifier = Modifier
                            .width(88.dp)
                            .padding(start = 2.dp)
                            .onFocusChanged { state ->
                                hexFocused = state.isFocused
                                if (!state.isFocused) hexText = hexOf(currentColor())
                            },
                        decorationBox = { inner ->
                            Column {
                                inner()
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(MaterialTheme.colorScheme.primary),
                                )
                            }
                        },
                    )
                }

                if (showPresets) {
                    Spacer(Modifier.height(14.dp))
                    PresetGrid(onPick = { applyColor(it) })
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { showPresets = !showPresets }) {
                        Text(if (showPresets) "自定义" else "预置颜色")
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("取消") }
                    TextButton(onClick = { onConfirm(newColor) }) {
                        Text("确认", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetGrid(onPick: (Int) -> Unit) {
    val presets = listOf(
        0xFFF44336, 0xFFE91E63, 0xFF9C27B0, 0xFF673AB7, 0xFF3F51B5, 0xFF2196F3,
        0xFF03A9F4, 0xFF00BCD4, 0xFF009688, 0xFF0F766E, 0xFF4CAF50, 0xFF8BC34A,
        0xFFCDDC39, 0xFFFFEB3B, 0xFFFFC107, 0xFFFF9800, 0xFFEA580C, 0xFF795548,
        0xFF9E9E9E, 0xFF607D8B, 0xFF111113, 0xFF000000, 0xFFFFFFFF, 0xFFF5F5F5,
    ).map { it.toInt() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        presets.chunked(8).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                row.forEach { color ->
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(color))
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            )
                            .clickable { onPick(color) },
                    )
                }
            }
        }
    }
}

private fun hexOf(color: Int): String =
    "%06X".format(color and 0x00FFFFFF)

private fun parseHex(text: String): Int? {
    val value = text.toLongOrNull(16) ?: return null
    return when (text.length) {
        6 -> (0xFF000000L or value).toInt()
        8 -> value.toInt()
        else -> null
    }
}
