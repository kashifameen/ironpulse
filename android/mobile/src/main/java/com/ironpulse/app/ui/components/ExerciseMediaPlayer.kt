package com.ironpulse.app.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.shared.Exercise
import kotlinx.coroutines.delay

@Composable
fun ExerciseMediaPlayer(
    exercise: Exercise,
    serverUrl: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val imageLoader = remember {
        ImageLoader.Builder(context)
            .components {
                if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory())
                else add(GifDecoder.Factory())
            }
            .build()
    }

    val mediaUrls = remember(exercise.id, serverUrl) {
        val custom = exercise.customMediaUrl?.let { path ->
            if (path.startsWith("http")) path else "${serverUrl.trimEnd('/')}$path"
        }
        if (custom != null) listOf(custom) else exercise.resolvedImageUrls()
    }

    var playing by remember { mutableStateOf(true) }
    var frameIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(mediaUrls, playing) {
        if (mediaUrls.size > 1 && playing) {
            while (true) {
                delay(1100)
                frameIndex = (frameIndex + 1) % mediaUrls.size
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceElevated),
        contentAlignment = Alignment.Center,
    ) {
        if (mediaUrls.isEmpty()) {
            Text("No demonstration media", color = TextMuted, fontSize = 13.sp)
        } else {
            val currentUrl = mediaUrls[frameIndex % mediaUrls.size]
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(currentUrl)
                    .crossfade(true)
                    .build(),
                imageLoader = imageLoader,
                contentDescription = exercise.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            if (mediaUrls.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (frameIndex == 0) "Start" else "Peak",
                        color = Color.White,
                        fontSize = 11.sp,
                    )
                    IconButton(onClick = { playing = !playing }) {
                        Icon(
                            imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Toggle animation",
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}
