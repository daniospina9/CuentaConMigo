package com.example.cuentaconmigo.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// === Colores crudos de marca (no entran en el ColorScheme de Material) ===
val BannerGreenDark = Color(0xFF023505)
val BannerGreenLight = Color(0xFF127E29)
val AiCardMint = Color(0xFFF0F6EE)
val AccountChipGreenLight = Color(0xFF95F652)
val AccountChipGreenDark = Color(0xFF0C7D22)
val CardSurface = Color(0xFFEFF3ED) // superficie de cards — tono intermedio, no blanco puro

// === La "caja" de tokens de marca: agrupa gradientes y colores propios ===
@Immutable
data class BrandColors(
    val bannerGradient: Brush,
    val aiMicGradient: Brush,
    val aiCardContainer: Color,
    val bannerOverlay: Color,     // overlay del dropdown sobre el banner
    val onBanner: Color,          // texto/íconos principales sobre el banner
    val onBannerVariant: Color,   // texto secundario sobre el banner
    val bannerDivider: Color,     // divisores sobre el banner
    val accountChipContainer: Brush, // fondo (gradiente translúcido) del chip de cuenta
    val accountChipIcon: Color,      // ícono del chip de cuenta de depósito
    val addButtonGradient: Brush,    // gradiente del botón "+" / acciones primarias
    val cardSurface: Color,          // fondo de las cards (tono intermedio)
    val positive: Color,             // semantic green for positive amounts/status text on surfaces
)

// === Instancia para tema CLARO ===
val LightBrand = BrandColors(
    bannerGradient = Brush.linearGradient(
        colors = listOf(BannerGreenDark, BannerGreenLight),
        start = Offset(0f, 0f),
        end = Offset(Float.POSITIVE_INFINITY, 0f)
    ),
    aiMicGradient = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to Color(0xFF49E53C),
            0.05f to Color(0xFF40D738),
            0.10f to Color(0xFF36CA35),
            0.15f to Color(0xFF2DBB32),
            0.21f to Color(0xFF26AD2F),
            0.28f to Color(0xFF20A02D),
            0.35f to Color(0xFF1C982B),
            0.42f to Color(0xFF19922A),
            0.50f to Color(0xFF178F29),
            0.60f to Color(0xFF168D29),
            0.70f to Color(0xFF168C28),
            0.80f to Color(0xFF158B28),
            1.0f to Color(0xFF158B28)
        ),
        start = Offset(0f, 0f),
        end = Offset(0f, Float.POSITIVE_INFINITY)
    ),
    aiCardContainer = AiCardMint,
    bannerOverlay = BannerGreenDark.copy(alpha = 0.3f),
    onBanner = Color.White,
    onBannerVariant = Color.White.copy(alpha = 0.7f),
    bannerDivider = Color.White.copy(alpha = 0.2f),
    accountChipContainer = Brush.linearGradient(
        colors = listOf(
            AccountChipGreenLight.copy(alpha = 0.50f),
            Color(0xFF3FA52B).copy(alpha = 0.42f)
        ),
        start = Offset(0f, 0f),
        end = Offset(0f, Float.POSITIVE_INFINITY)
    ),
    accountChipIcon = AccountChipGreenDark,
    cardSurface = CardSurface,
    positive = Color(0xFF2E7D32),
    addButtonGradient = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to Color(0xFF1EAD40),
            0.10f to Color(0xFF1A9E39),
            0.22f to Color(0xFF168F32),
            0.35f to Color(0xFF12802B),
            0.50f to Color(0xFF0D6F23),
            0.65f to Color(0xFF095E1B),
            0.80f to Color(0xFF054E14),
            1.0f to Color(0xFF023505)
        ),
        start = Offset(0f, 0f),
        end = Offset(0f, Float.POSITIVE_INFINITY)
    ),
)

// === Instancia para tema OSCURO ===
// Banner and mic/add gradients keep the green identity; card surfaces are dark greenish grays
// that sit slightly above DarkColorScheme.surface (Gray10).
val DarkBrand = BrandColors(
    bannerGradient = LightBrand.bannerGradient,
    aiMicGradient = LightBrand.aiMicGradient,
    aiCardContainer = Color(0xFF1F2B22),
    bannerOverlay = BannerGreenDark.copy(alpha = 0.3f),
    onBanner = Color.White,
    onBannerVariant = Color.White.copy(alpha = 0.7f),
    bannerDivider = Color.White.copy(alpha = 0.2f),
    // Dark mode inverts the chip hierarchy: subtle green tint behind, bright icon on top.
    // Reusing the light translucent gradient over a dark card yields a mid green with the
    // same luminance as the dark icon, which makes the wallet disappear.
    accountChipContainer = Brush.linearGradient(
        colors = listOf(
            AccountChipGreenLight.copy(alpha = 0.18f),
            Color(0xFF3FA52B).copy(alpha = 0.12f)
        ),
        start = Offset(0f, 0f),
        end = Offset(0f, Float.POSITIVE_INFINITY)
    ),
    accountChipIcon = AccountChipGreenLight,
    cardSurface = Color(0xFF1E2620),
    addButtonGradient = LightBrand.addButtonGradient,
    positive = Green80,
)

// === El "cableado": deja la caja disponible en todo el árbol de composables ===
val LocalBrand = staticCompositionLocalOf { LightBrand }

// === Atajo de lectura, en simetría con MaterialTheme.colorScheme ===
val MaterialTheme.brand: BrandColors
    @Composable
    @ReadOnlyComposable
    get() = LocalBrand.current
