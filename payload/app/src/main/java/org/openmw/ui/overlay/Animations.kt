package org.openmw.ui.overlay

import android.content.Context
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.openmw.utils.GameFilesPreferences

@Composable
fun getAnimations(): Map<String, Pair<EnterTransition, ExitTransition>> {
    val density = LocalDensity.current

    val slideVerticallyEnter = slideInVertically(
        initialOffsetY = { with(density) { -20.dp.roundToPx() } },
        animationSpec = tween(durationMillis = 1000)
    ) + expandVertically(
        expandFrom = Alignment.Bottom,
        animationSpec = tween(durationMillis = 1000)
    ) + fadeIn(
        initialAlpha = 0.3f,
        animationSpec = tween(durationMillis = 1000)
    )

    val slideVerticallyExit = slideOutVertically(
        targetOffsetY = { with(density) { -20.dp.roundToPx() } },
        animationSpec = tween(durationMillis = 1000)
    ) + shrinkVertically(
        animationSpec = tween(durationMillis = 1000)
    ) + fadeOut(
        animationSpec = tween(durationMillis = 1000)
    )

    val slideHorizontallyEnter = slideInHorizontally(
        initialOffsetX = { with(density) { -200.dp.roundToPx() } },
        animationSpec = tween(durationMillis = 1000)
    ) + fadeIn(
        initialAlpha = 0.3f,
        animationSpec = tween(durationMillis = 1000)
    )

    val slideHorizontallyExit = slideOutHorizontally(
        targetOffsetX = { with(density) { 200.dp.roundToPx() } },
        animationSpec = tween(durationMillis = 1000)
    ) + fadeOut(
        animationSpec = tween(durationMillis = 1000)
    )

    val scaleAnimationEnter = scaleIn(
        initialScale = 0.5f,
        animationSpec = tween(durationMillis = 1000)
    ) + fadeIn(
        initialAlpha = 0.3f,
        animationSpec = tween(durationMillis = 1000)
    )

    val scaleAnimationExit = scaleOut(
        targetScale = 0.5f,
        animationSpec = tween(durationMillis = 1000)
    ) + fadeOut(
        animationSpec = tween(durationMillis = 1000)
    )

    val rotateAnimationEnter = fadeIn(
        initialAlpha = 0.3f,
        animationSpec = tween(durationMillis = 1000)
    )

    val rotateAnimationExit = fadeOut(
        animationSpec = tween(durationMillis = 1000)
    )

    val bounceIn = scaleIn(
        initialScale = 0.5f,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing)
    ) + fadeIn(
        initialAlpha = 0.3f,
        animationSpec = tween(durationMillis = 800)
    )

    val bounceOut = scaleOut(
        targetScale = 0.5f,
        animationSpec = tween(durationMillis = 800, easing = FastOutSlowInEasing)
    ) + fadeOut(
        animationSpec = tween(durationMillis = 800)
    )

    val fadeThroughIn = fadeIn(
        initialAlpha = 0.3f,
        animationSpec = tween(durationMillis = 600)
    ) + scaleIn(
        initialScale = 0.8f,
        animationSpec = tween(durationMillis = 600)
    )

    val fadeThroughOut = fadeOut(
        animationSpec = tween(durationMillis = 600)
    ) + scaleOut(
        targetScale = 0.8f,
        animationSpec = tween(durationMillis = 600)
    )

    val delayedSlideIn = slideInVertically(
        initialOffsetY = { with(density) { -20.dp.roundToPx() } },
        animationSpec = tween(durationMillis = 1200)
    ) + fadeIn(
        initialAlpha = 0.3f,
        animationSpec = tween(durationMillis = 1200)
    )

    val delayedSlideOut = slideOutVertically(
        targetOffsetY = { with(density) { 20.dp.roundToPx() } },
        animationSpec = tween(durationMillis = 1200)
    ) + fadeOut(
        animationSpec = tween(durationMillis = 1200)
    )

    val shrinkToCenterIn = scaleIn(
        initialScale = 0.8f,
        animationSpec = tween(durationMillis = 700)
    ) + fadeIn(
        initialAlpha = 0.3f,
        animationSpec = tween(durationMillis = 700)
    )

    val shrinkToCenterOut = scaleOut(
        targetScale = 0.8f,
        animationSpec = tween(durationMillis = 700)
    ) + fadeOut(
        animationSpec = tween(durationMillis = 700)
    )

    return mapOf(
        "Slide Vertically" to (slideVerticallyEnter to slideVerticallyExit),
        "Slide Horizontally" to (slideHorizontallyEnter to slideHorizontallyExit),
        "Scale" to (scaleAnimationEnter to scaleAnimationExit),
        "Rotate" to (rotateAnimationEnter to rotateAnimationExit),
        "Bounce" to (bounceIn to bounceOut),
        "Fade Through" to (fadeThroughIn to fadeThroughOut),
        "Delayed Slide" to (delayedSlideIn to delayedSlideOut),
        "Shrink to Center" to (shrinkToCenterIn to shrinkToCenterOut)
    )
}

@Composable
fun AnimationSettings(context: Context, scope: CoroutineScope) {
    val animations = getAnimations()
    var selectedAnimation by remember { mutableStateOf("Slide Vertically") }
    var expanded by remember { mutableStateOf(false) }

    Column {
        Text(
            text = "Select Animation Style",
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        )
        Box(modifier = Modifier
            .fillMaxWidth()
            .padding(8.dp)) {
            Text(
                text = selectedAnimation,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true },
                color = Color.White
            )
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                animations.keys.forEach { animation ->
                    DropdownMenuItem(
                        text = { Text(animation, color = Color.White) },
                        onClick = {
                            selectedAnimation = animation
                            expanded = false
                            scope.launch {
                                // Save the selected animation to DataStore
                                GameFilesPreferences.setSelectedAnimation(context, animation)
                            }
                        }
                    )
                }
            }
        }
    }
}
