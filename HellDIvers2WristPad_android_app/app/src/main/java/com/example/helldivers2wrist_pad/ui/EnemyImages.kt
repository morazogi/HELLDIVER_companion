package com.example.helldivers2wrist_pad.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.helldivers2wrist_pad.advisor.EnemyPart
import com.example.helldivers2wrist_pad.systems.EnemyImageLogic

/**
 * Enemy icon + highlighted body-part image with part buttons, for the
 * SYSTEMS enemies category. Images are bundled WebP assets built from the
 * Helldivers Wiki anatomy highlights; parts the wiki has no highlight for
 * show an explicit note instead of a wrong picture.
 */
@Composable
fun EnemyImagePanel(faction: String, enemy: String, parts: List<EnemyPart>) {
    val context = LocalContext.current
    val partFiles = remember(faction, enemy) {
        runCatching {
            context.assets.list(EnemyImageLogic.partsDir(faction, enemy))?.toList()
        }.getOrNull() ?: emptyList()
    }
    var selectedPart by remember(faction, enemy) {
        mutableStateOf(parts.firstOrNull()?.part)
    }
    var selectedView by remember(faction, enemy) { mutableStateOf<String?>(null) }

    AssetImage(
        path = EnemyImageLogic.iconPath(faction, enemy),
        contentDescription = "$enemy icon",
        modifier = Modifier.fillMaxWidth().height(150.dp),
    )

    val part = parts.firstOrNull { it.part == selectedPart } ?: parts.firstOrNull()
    if (part != null) {
        FilterChips(
            options = parts.map { it.part.uppercase() to it.part },
            selected = part.part,
            onSelect = { chosen ->
                selectedPart = chosen
                selectedView = null
            },
        )
        val views = EnemyImageLogic.viewsFor(part.part, partFiles)
        if (views.isEmpty()) {
            Text(
                "No highlighted image for ${part.part} on the wiki.",
                color = Color.Gray,
                fontSize = 12.sp,
            )
        } else {
            val view = selectedView?.takeIf { it in views } ?: views.first()
            if (views.size > 1) {
                FilterChips(
                    options = views.map { (it ?: "VIEW").uppercase() to it },
                    selected = view,
                    onSelect = { selectedView = it },
                )
            }
            val path = EnemyImageLogic.partImagePath(faction, enemy, part.part, view, partFiles)
            if (path != null) {
                AssetImage(
                    path = path,
                    contentDescription = "$enemy ${part.part} highlighted" +
                        (view?.let { ", $it view" } ?: ""),
                    modifier = Modifier.fillMaxWidth().height(220.dp),
                )
            }
            Text(
                "${part.part} highlighted" + (view?.let { " · $it view" } ?: "") +
                    " · image: helldivers.wiki.gg",
                color = Color.Gray,
                fontSize = 11.sp,
            )
        }
        EnemyPartRow(part)
    }
}

/** Loads a bundled asset image; renders nothing when the file is absent. */
@Composable
fun AssetImage(path: String, contentDescription: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap = remember(path) {
        runCatching {
            context.assets.open(path).use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    }
}
