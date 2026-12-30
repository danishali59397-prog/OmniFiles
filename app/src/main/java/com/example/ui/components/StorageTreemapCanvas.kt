package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.engines.TreemapNode
import com.example.ui.theme.*
import com.example.utils.FormatUtils

private val treemapPalette = listOf(
    EmeraldMint, CobaltBlue, CyberViolet, SolarAmber, CoralRed,
    Color(0xFF14B8A6), Color(0xFF6366F1), Color(0xFFF59E0B), Color(0xFFEC4899)
)

private data class TileRect(
    val node: TreemapNode,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val color: Color
)

/**
 * Interactive Compose Canvas proportional Storage Treemap.
 * Tap any tile to drill directly into that folder.
 */
@Composable
fun StorageTreemapCanvas(
    nodes: List<TreemapNode>,
    onNodeTap: (TreemapNode) -> Unit,
    modifier: Modifier = Modifier
) {
    if (nodes.isEmpty()) return
    val total = remember(nodes) { nodes.sumOf { it.sizeBytes }.coerceAtLeast(1L) }
    var lastRects by remember { mutableStateOf<List<TileRect>>(emptyList()) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(OledSurfaceContainer)
            .border(1.dp, OledOutlineVariant, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Interactive Storage Treemap (tap to open)", style = MaterialTheme.typography.titleSmall)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(nodes) {
                    detectTapGestures { pos ->
                        val hit = lastRects.firstOrNull { r ->
                            pos.x in r.left..(r.left + r.width) && pos.y in r.top..(r.top + r.height)
                        }
                        if (hit != null) onNodeTap(hit.node)
                    }
                }
        ) {
            val rects = layoutTreemap(nodes, total, size.width, size.height)
            lastRects = rects
            rects.forEach { r ->
                drawRoundRect(
                    color = r.color.copy(alpha = 0.78f),
                    topLeft = Offset(r.left + 2f, r.top + 2f),
                    size = Size((r.width - 4f).coerceAtLeast(1f), (r.height - 4f).coerceAtLeast(1f)),
                    cornerRadius = CornerRadius(10f, 10f)
                )
            }
        }
        // Compact legend chips for top 6 items
        nodes.take(6).forEachIndexed { idx, node ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(treemapPalette[idx % treemapPalette.size])
                    )
                    Text(
                        node.name,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    FormatUtils.formatSize(node.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

private fun layoutTreemap(
    nodes: List<TreemapNode>,
    totalBytes: Long,
    width: Float,
    height: Float
): List<TileRect> {
    val result = mutableListOf<TileRect>()
    var x = 0f
    var y = 0f
    var remW = width
    var remH = height
    var remBytes = totalBytes.toFloat()

    nodes.forEachIndexed { idx, node ->
        if (remBytes <= 0f || remW <= 1f || remH <= 1f) return@forEachIndexed
        val fraction = (node.sizeBytes.toFloat() / remBytes).coerceIn(0.05f, 1f)
        val color = treemapPalette[idx % treemapPalette.size]
        if (remW >= remH) {
            val tileW = remW * fraction
            result.add(TileRect(node, x, y, tileW, remH, color))
            x += tileW
            remW -= tileW
        } else {
            val tileH = remH * fraction
            result.add(TileRect(node, x, y, remW, tileH, color))
            y += tileH
            remH -= tileH
        }
        remBytes -= node.sizeBytes.toFloat()
    }
    return result
}
