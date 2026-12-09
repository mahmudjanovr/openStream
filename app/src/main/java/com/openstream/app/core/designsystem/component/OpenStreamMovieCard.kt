package com.openstream.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.openstream.app.R
import com.openstream.app.core.designsystem.theme.OpenStreamTheme
import com.openstream.app.domain.model.Movie
import kotlin.math.roundToInt

enum class MovieCardStyle {
    Portrait,
    Landscape
}

@Composable
fun OpenStreamMovieCard(
    movie: Movie,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardStyle: MovieCardStyle = MovieCardStyle.Portrait,
    cardWidth: Dp? = if (cardStyle == MovieCardStyle.Portrait) 144.dp else 240.dp,
    showProgress: Boolean = movie.playbackProgressPercentage != null
) {
    val cardModifier = if (cardWidth != null) {
        modifier.width(cardWidth)
    } else {
        modifier.fillMaxWidth()
    }

    val shape = OpenStreamTheme.shapes.medium
    val aspectRatio = if (cardStyle == MovieCardStyle.Portrait) 2f / 3f else 16f / 9f
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val targetWidthDp = cardWidth ?: ((screenWidthDp / 2f).dp.coerceIn(140.dp, 220.dp))
    val targetWidthPx = remember(targetWidthDp, density) {
        with(density) { targetWidthDp.roundToPx().coerceAtLeast(1) }
    }
    val targetHeightPx = remember(targetWidthPx, aspectRatio) {
        (targetWidthPx / aspectRatio).roundToInt().coerceAtLeast(1)
    }

    val imageUrl = if (cardStyle == MovieCardStyle.Landscape && movie.backdropUrl.isNotBlank()) {
        movie.backdropUrl
    } else {
        movie.posterUrl.ifBlank { movie.backdropUrl.ifBlank { movie.heroImageUrl } }
    }
    val imageRequest = remember(context, imageUrl, targetWidthPx, targetHeightPx) {
        if (imageUrl.isNotBlank()) {
            ImageRequest.Builder(context)
                .data(imageUrl)
                .size(targetWidthPx, targetHeightPx)
                .precision(Precision.INEXACT)
                .allowRgb565(true) // Opaque small cards save 50% bitmap RAM; Coil preserves alpha if present
                .crossfade(200)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build()
        } else {
            null
        }
    }
    var isImageLoaded by remember(imageUrl) { mutableStateOf(false) }

    val backgroundColor = OpenStreamTheme.colors.background
    val bottomScrimGradient = remember(backgroundColor) {
        Brush.verticalGradient(
            colors = listOf(Color.Transparent, backgroundColor.copy(alpha = 0.9f))
        )
    }

    val cardDescription = if (showProgress && movie.playbackProgressPercentage != null) {
        val percentInt = (movie.playbackProgressPercentage * 100).toInt()
        "${movie.title}, ${movie.year}, ${movie.genre}, ${stringResource(R.string.home_progress_label, percentInt)}"
    } else {
        "${movie.title}, ${movie.year}, ${movie.genre}"
    }

    Column(
        modifier = cardModifier
            .clip(shape)
            .semantics(mergeDescendants = true) {
                contentDescription = cardDescription
                role = Role.Button
            }
            .clickable(
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = rememberRipple(bounded = true, color = OpenStreamTheme.colors.accent),
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(shape)
                .background(OpenStreamTheme.colors.surfaceElevated)
                .border(1.dp, OpenStreamTheme.colors.border, shape)
        ) {
            if (imageRequest == null || !isImageLoaded) {
                OpenStreamPosterPlaceholder(
                    title = movie.title,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { isImageLoaded = true },
                    onError = { isImageLoaded = false },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Cinematic gradient overlay on bottom of card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (cardStyle == MovieCardStyle.Portrait) 54.dp else 40.dp)
                    .align(Alignment.BottomCenter)
                    .background(bottomScrimGradient)
            )

            // Year or rating pill in top right corner
            OpenStreamBadge(
                text = "${movie.year}",
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
                variant = OpenStreamBadgeVariant.Gold
            )

            // Playback progress bar for continue watching
            if (showProgress && movie.playbackProgressPercentage != null) {
                LinearProgressIndicator(
                    progress = { movie.playbackProgressPercentage },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .align(Alignment.BottomCenter),
                    color = OpenStreamTheme.colors.accent,
                    trackColor = OpenStreamTheme.colors.surfaceElevated.copy(alpha = 0.8f)
                )
            }
        }

        Spacer(modifier = Modifier.height(OpenStreamTheme.spacing.small))

        Text(
            text = movie.title,
            style = OpenStreamTheme.typography.titleSmall,
            color = OpenStreamTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = movie.genre,
                style = OpenStreamTheme.typography.bodySmall,
                color = OpenStreamTheme.colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (showProgress && movie.playbackProgressPercentage != null) {
                val percentInt = (movie.playbackProgressPercentage * 100).toInt()
                Text(
                    text = " • $percentInt%",
                    style = OpenStreamTheme.typography.bodySmall,
                    color = OpenStreamTheme.colors.textSecondary
                )
            }
        }
    }
}
