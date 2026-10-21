package com.mibateria.app.ui.components

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mibateria.app.R

/** The installed app's version name, e.g. "0.6.0". */
fun appVersionName(context: Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

/**
 * Developer credit and version. The [compact] form is a two-line footer for the first screen; the full
 * form adds the app icon and name and is used in Settings.
 */
@Composable
fun AboutFooter(modifier: Modifier = Modifier, compact: Boolean = false) {
    val version = appVersionName(LocalContext.current)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (compact) {
            Text(
                "${stringResource(R.string.app_name)} · ${stringResource(R.string.about_version_short, version)}",
                style = MaterialTheme.typography.labelMedium,
                color = muted,
            )
        } else {
            Image(
                painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colorResource(R.color.ic_launcher_background))
                    .graphicsLayer(scaleX = 1.45f, scaleY = 1.45f),
            )
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.settings_version, version), style = MaterialTheme.typography.bodySmall, color = muted)
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.about_developed_by), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
        }
        Text(stringResource(R.string.about_copyright), style = MaterialTheme.typography.labelMedium, color = muted, textAlign = TextAlign.Center)
        if (compact) {
            Text(stringResource(R.string.about_developed_by), style = MaterialTheme.typography.labelSmall, color = muted.copy(alpha = 0.8f))
        }
    }
}
