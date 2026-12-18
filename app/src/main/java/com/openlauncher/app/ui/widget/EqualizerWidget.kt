package com.openlauncher.app.ui.widget

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openlauncher.app.model.EqualizerTarget
import com.openlauncher.app.ui.theme.LauncherTheme

/**
 * One big button to the head unit's equalizer. [target] is what a tap opens (the unit's EQ app, a picked app, or
 * Android's own equalizer); null when nothing was found, and a tap asks for an app. The corner button picks another.
 */
@Composable
fun EqualizerWidget(
    target: EqualizerTarget?,
    accent: Color,
    isEditing: Boolean,
    onOpen: () -> Unit,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor = LauncherTheme.colors.content
    val subColor     = LauncherTheme.colors.contentSecondary

    Box(modifier = modifier.then(if (isEditing) Modifier else Modifier.clickable(onClick = onOpen))) {
        Column(
            modifier            = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Default.Equalizer, contentDescription = null, tint = contentColor, // accent can be white: invisible by day
                modifier = Modifier.weight(1f, fill = false).sizeIn(maxWidth = 88.dp, maxHeight = 88.dp).aspectRatio(1f)
            )
            Spacer(Modifier.height(8.dp))
            Text("EQUALIZER", color = contentColor, fontSize = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp)
            Spacer(Modifier.height(2.dp))
            Text(
                text      = target?.label ?: "Tap to choose your EQ app",
                color     = subColor,
                fontSize  = 14.sp,
                maxLines  = 1,
                overflow  = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }

        if (target != null && !isEditing) {
            Box(
                modifier         = Modifier.align(Alignment.TopEnd).size(44.dp).clickable(onClick = onChoose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.SwapHoriz, contentDescription = "Choose another app", tint = subColor, modifier = Modifier.size(20.dp))
            }
        }
    }
}
