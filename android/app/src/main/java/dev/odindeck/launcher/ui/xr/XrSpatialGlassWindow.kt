package dev.odindeck.launcher.ui.xr

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.odindeck.launcher.ui.companion.SbsDepthPlane
import dev.odindeck.launcher.ui.companion.sbsDepthPlane
import dev.odindeck.launcher.ui.components.ConsoleGlassOverlayCard
import dev.odindeck.launcher.ui.components.ConsoleGlassTokens
import dev.odindeck.launcher.ui.systems.SystemIconBadge

@Composable
fun XrSpatialGlassWindow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        SpatialBackdropAura(heroUrl = null)
        ConsoleGlassOverlayCard(
            contentPadding = PaddingValues(0.dp),
            modifier =
                Modifier
                    .widthIn(max = 1160.dp)
                    .fillMaxSize()
                    .padding(top = 12.dp, start = 28.dp, end = 28.dp, bottom = 20.dp)
                    .sbsDepthPlane(SbsDepthPlane.FOCUSED_ROW),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                content()
            }
        }
    }
}

@Composable
internal fun SpatialBackdropAura(heroUrl: String?) {
    val accent = MaterialTheme.colorScheme.primary
    Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.BACKDROP).background(Color.Black)) {
        if (!heroUrl.isNullOrBlank()) {
            AsyncImage(
                model = heroUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.16f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(listOf(accent.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.92f), Color.Black)),
            ),
        )
    }
}

@Composable
internal fun SpatialArtworkOrTitle(
    url: String?,
    title: String,
) {
    if (!url.isNullOrBlank()) {
        AsyncImage(model = url, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    } else {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(10.dp),
        )
    }
}

@Composable
internal fun SpatialEmptyGlassCard(
    title: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier =
            modifier
                .sbsDepthPlane(SbsDepthPlane.BACKGROUND_ROWS)
                .clip(shape)
                .background(ConsoleGlassTokens.surfaceColor())
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)), shape)
                .padding(horizontal = 28.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Button(onClick = onAction) { Text(actionLabel) }
    }
}

@Composable
internal fun XmbLeftAnchorCard(
    anchor: XrSpatialXmbAnchor,
    entered: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val slidePx by animateFloatAsState(
        targetValue = if (entered) 0f else with(density) { 120.dp.toPx() },
        animationSpec = spring(0.84f, 360f),
        label = "xr_xmb_anchor_slide",
    )
    val shape = RoundedCornerShape(22.dp)
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    Column(
        modifier =
            modifier
                .padding(start = 36.dp)
                .width(210.dp)
                .sbsDepthPlane(SbsDepthPlane.HUD_ANCHOR)
                .graphicsLayer {
                    translationX = slidePx
                    rotationY = 8f
                    cameraDistance = 12f * density.density
                }.clip(shape)
                .background(ConsoleGlassTokens.surfaceColor())
                .border(BorderStroke(1.dp, borderColor), shape)
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!anchor.slug.isNullOrBlank()) {
            SystemIconBadge(slug = anchor.slug, customIconPath = anchor.customIconPath, size = 104.dp)
        }
        Text(
            text = anchor.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(anchor.subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
