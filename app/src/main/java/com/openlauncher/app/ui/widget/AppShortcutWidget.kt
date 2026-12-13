package com.openlauncher.app.ui.widget

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.openlauncher.app.model.AppInfo
import com.openlauncher.app.ui.theme.LauncherTheme

/**
 * One big button that opens an app: by default Zlink (Android Auto / CarPlay from the phone), so the way back to
 * the phone's screen is one tap from home. The small button in the corner picks another app.
 */
@Composable
fun AppShortcutWidget(
    app: AppInfo?,
    accent: Color,
    isEditing: Boolean,
    onLaunch: () -> Unit,
    onChoose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor = LauncherTheme.colors.content
    val subColor     = LauncherTheme.colors.contentSecondary

    Box(
        modifier = modifier.then(
            if (isEditing) Modifier else Modifier.clickable(onClick = if (app != null) onLaunch else onChoose)
        )
    ) {
        Column(
            modifier            = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (app != null) {
                val bmp = remember(app.packageName) {
                    try { app.icon.toBitmap(192, 192) } catch (_: Exception) { null }
                }
                if (bmp != null) {
                    Image(
                        painter            = BitmapPainter(bmp.asImageBitmap()),
                        contentDescription = null,
                        modifier           = Modifier.weight(1f, fill = false).sizeIn(maxWidth = 96.dp, maxHeight = 96.dp).aspectRatio(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text       = app.appName,
                    color      = contentColor,
                    fontSize   = 20.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis,
                    textAlign  = TextAlign.Center
                )
            } else {
                Icon(Icons.Default.Add, contentDescription = null, tint = accent, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    text      = "Choose an app",
                    color     = subColor,
                    fontSize  = 16.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        if (app != null && !isEditing) {
            Box(
                modifier         = Modifier
                    .align(Alignment.TopEnd)
                    .size(44.dp)
                    .clickable(onClick = onChoose),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.SwapHoriz, contentDescription = "Choose another app", tint = subColor, modifier = Modifier.size(20.dp))
            }
        }
    }
}
