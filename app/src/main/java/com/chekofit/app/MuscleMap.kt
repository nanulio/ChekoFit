package com.chekofit.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

// Half silhouettes in a common coordinate space. Mirror around the spine.
private class Silhouette(back: Boolean) {
    val parts = mutableListOf<Pair<String, Path>>()
    private fun region(group: String, outline: String) {
        parts.add(group to PathParser().parsePathString(outline).toPath())
    }

    init {
        region("", "M0 1 Q12 1 11 14 Q10 28 0 30 Z")
        region("", "M0 32 L7 29 L9 35 L21 40 L0 40 Z")
        region("Плечи", "M24 41 Q39 39 40 61 Q33 56 29 57 L22 47 Z")
        region("Предплечья", "M38 83 L48 80 Q54 84 58 110 L52 113 Q40 96 38 83 Z")
        region("", "M53 115 L59 112 Q66 116 65 127 L60 130 L55 121 L53 124 Z")
        region("Икры", "M10 170 L24 170 Q31 184 23 202 L22 217 L15 217 Q14 202 10 192 Q7 181 10 170 Z")
        region("", "M15 219 L22 219 L30 229 Q30 234 15 232 Z")
        if (back) {
            region("Трицепс", "M29 59 Q41 58 47 78 L37 81 Q29 74 29 59 Z")
            region("Спина", "M1 42 L22 42 L20 48 L1 74 Z")
            region("Спина", "M3 75 L21 50 L28 60 Q27 77 19 87 L18 98 L2 105 Z")
            region("Ягодицы", "M1 107 L19 100 Q25 108 24 123 Q8 131 1 120 Z")
            region("Задняя поверхность бедра", "M2 124 Q10 131 25 125 Q29 142 23 168 L11 168 Q3 148 2 124 Z")
        } else {
            region("Бицепс", "M29 59 Q41 58 46 78 L37 81 Q29 75 29 59 Z")
            region("Грудь", "M1 44 Q9 41 20 42 L20 48 L28 59 Q22 70 1 65 Z")
            region("Пресс", "M11 68 Q22 68 27 63 L18 88 L19 98 L10 105 Z")
            for (y in listOf(68, 78, 88)) {
                region("Пресс", "M1 $y h8 v8 h-8 Z")
            }
            region("Пресс", "M1 98 L9 98 L8 107 L1 114 Z")
            region("", "M1 117 L18 101 L19 110 L2 123 Z")
            region("Квадрицепс", "M2 126 L21 106 Q30 131 24 157 L11 158 Q5 149 2 126 Z")
            region("", "M11 160 L24 159 L23 168 L11 168 Z")
        }
    }
}

private val figures = listOf(Silhouette(false), Silhouette(true))

@Composable
fun MuscleMap(primary: String, secondary: List<String>) {
    val palette = MaterialTheme.colorScheme
    val accent = palette.primary
    val support = if (palette.surface.luminance() < .5f) Color(0xFFFFBB72) else Color(0xFFB25413)
    val neutral = palette.onSurface.copy(alpha = .23f)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.fillMaxWidth().height(182.dp)) {
            val factor = minOf(size.width / 300f, size.height / 238f)
            figures.forEachIndexed { index, figure ->
                translate(center.x + (index * 2 - 1) * 75f * factor, center.y - 117f * factor) {
                    for (side in listOf(-1f, 1f)) {
                        scale(side * factor, factor, Offset.Zero) {
                            for ((group, path) in figure.parts) {
                                val color = when {
                                    group.isEmpty() -> neutral
                                    primary == group || primary == "Всё тело" -> accent
                                    group in secondary -> support
                                    else -> neutral
                                }
                                drawPath(path, color)
                            }
                        }
                    }
                }
            }
        }
        MapKey(accent, "Основная группа — $primary")
        if (secondary.isNotEmpty()) MapKey(support, "Дополнительно — " + secondary.joinToString(", "))
    }
}

@Composable
private fun MapKey(tint: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).background(tint, CircleShape))
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
