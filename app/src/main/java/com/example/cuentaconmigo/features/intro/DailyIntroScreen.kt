package com.example.cuentaconmigo.features.intro

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.cuentaconmigo.R
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private val LogoSize = 288.dp // matches the Android 12+ splash icon canvas
private val LogoShift = 44.dp
private val TaglineOffset = 112.dp
private val TaglineSlide = 20.dp

// How long the fully revealed tagline stays on screen before the intro fades out.
private const val TaglineReadingTimeMillis = 1_500L

/**
 * Starts identical to the system splash (same color, logo, size and position),
 * then lifts the logo and reveals the tagline. Tap anywhere to skip.
 */
@Composable
fun DailyIntroScreen(onFinished: () -> Unit) {
    val density = LocalDensity.current
    val logoShift = remember { Animatable(0f) }
    val taglineProgress = remember { Animatable(0f) }
    val finished = remember { booleanArrayOf(false) }
    val finishOnce = {
        if (!finished[0]) {
            finished[0] = true
            onFinished()
        }
    }

    BackHandler(onBack = finishOnce)
    LightSystemBarIconsWhileVisible()

    LaunchedEffect(Unit) {
        delay(150)
        coroutineScope {
            val spec = tween<Float>(durationMillis = 550, easing = FastOutSlowInEasing)
            async { logoShift.animateTo(1f, spec) }
            async {
                delay(200)
                taglineProgress.animateTo(1f, tween(durationMillis = 500, easing = FastOutSlowInEasing))
            }
        }
        delay(TaglineReadingTimeMillis)
        finishOnce()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colorResource(R.color.splash_background))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = finishOnce,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier
                .size(LogoSize)
                .graphicsLayer { translationY = -with(density) { LogoShift.toPx() } * logoShift.value },
        )
        Column(
            modifier = Modifier
                .offset(y = TaglineOffset)
                .graphicsLayer {
                    alpha = taglineProgress.value
                    translationY = with(density) { TaglineSlide.toPx() } * (1f - taglineProgress.value)
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Cuenta con Migo",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Tus finanzas a la mano",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * The intro paints the brand green behind the status and navigation bars, but the app theme
 * asks for dark bar icons in light mode. Force light icons while the intro is on screen and
 * restore the previous appearance when it leaves.
 */
@Composable
private fun LightSystemBarIconsWhileVisible() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window ?: return@DisposableEffect onDispose {}
        val controller = WindowCompat.getInsetsController(window, view)
        val previousStatus = controller.isAppearanceLightStatusBars
        val previousNavigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        onDispose {
            controller.isAppearanceLightStatusBars = previousStatus
            controller.isAppearanceLightNavigationBars = previousNavigation
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
