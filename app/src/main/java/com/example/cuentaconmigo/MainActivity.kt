package com.example.cuentaconmigo

import android.os.Bundle
import android.view.animation.AccelerateInterpolator
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.example.cuentaconmigo.features.intro.DailyIntroGate
import com.example.cuentaconmigo.features.intro.DailyIntroScreen
import com.example.cuentaconmigo.features.intro.SharedPreferencesLastIntroDateStore
import com.example.cuentaconmigo.features.main.AppNavGraph
import com.example.cuentaconmigo.ui.theme.CuentaConMigoTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)

        // Only a fresh launch is eligible; rotation/recreation must not replay the intro.
        val showIntro = savedInstanceState == null &&
            DailyIntroGate(SharedPreferencesLastIntroDateStore(this)).shouldShowAndMark()

        splashScreen.setOnExitAnimationListener { provider ->
            if (showIntro) {
                // The Compose intro starts identical to the splash: hand off with no animation.
                provider.remove()
            } else {
                provider.iconView.animate()
                    .scaleX(1.15f)
                    .scaleY(1.15f)
                    .alpha(0f)
                    .setDuration(SPLASH_EXIT_MS)
                    .setInterpolator(AccelerateInterpolator())
                    .withEndAction { provider.remove() }
                    .start()
                provider.view.animate()
                    .alpha(0f)
                    .setDuration(SPLASH_EXIT_MS)
                    .start()
            }
        }

        enableEdgeToEdge()
        setContent {
            CuentaConMigoTheme {
                var introVisible by remember { mutableStateOf(showIntro) }
                Box(Modifier.fillMaxSize()) {
                    AppNavGraph()
                    AnimatedVisibility(
                        visible = introVisible,
                        exit = fadeOut(tween(INTRO_FADE_MS)),
                    ) {
                        DailyIntroScreen(onFinished = { introVisible = false })
                    }
                }
            }
        }
    }

    private companion object {
        const val SPLASH_EXIT_MS = 300L
        const val INTRO_FADE_MS = 300
    }
}
