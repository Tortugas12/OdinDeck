package dev.odindeck.launcher.ui.xr

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import dev.odindeck.launcher.ui.systems.SystemIconBadge

private val SpatialGlassSurface = Color(0xD9101520)
private val EmptyGlassSurface = Color(0xCC111622)

@Composable
fun XrSpatialGlassWindow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val entranceScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.96f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "xr_glass_window_scale",
    )
    val entranceAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 340f),
        label = "xr_glass_window_alpha",
    )
    val shape = RoundedCornerShape(24.dp)
    val borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)

    Box(modifier = modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().sbsDepthPlane(SbsDepthPlane.BACKDROP).background(Color.Black))
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(top = 74.dp, start = 56.dp, end = 56.dp, bottom = 24.dp)
                    .sbsDepthPlane(SbsDepthPlane.BACKGROUND_ROWS)
                    .graphicsLayer {
                        scaleX = entranceScale
                        scaleY = entranceScale
                        alpha = entranceAlpha
                    }.clip(shape)
                    .background(SpatialGlassSurface)
                    .border(BorderStroke(1.dp, borderColor), shape),
        ) {
            content()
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
                .background(EmptyGlassSurface)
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
                .padding(start = 28.dp)
                .width(164.dp)
                .sbsDepthPlane(SbsDepthPlane.HUD_ANCHOR)
                .graphicsLayer {
                    translationX = slidePx
                    rotationY = 8f
                    cameraDistance = 12f * density.density
                }.clip(shape)
                .background(EmptyGlassSurface)
                .border(BorderStroke(1.dp, borderColor), shape)
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (!anchor.slug.isNullOrBlank()) {
            SystemIconBadge(slug = anchor.slug, customIconPath = anchor.customIconPath, size = 76.dp)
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
