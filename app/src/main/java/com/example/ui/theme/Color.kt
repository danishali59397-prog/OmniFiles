package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Soft "Slate & Sage" Eye-Comfort Dark Surfaces (Zero pure #000000 / glare)
val OledBlack = Color(0xFF111418)          // Main Charcoal Slate canvas
val OledSurface = Color(0xFF191E24)        // Primary elevated card / row / sheet
val OledSurfaceContainer = Color(0xFF191E24)
val OledSurfaceHigh = Color(0xFF212830)    // Subtle active / header surface
val OledSurfaceHighest = Color(0xFF27303A)
val OledOutline = Color(0xFF2A323C)        // Gentle 1.dp hairline border
val OledOutlineVariant = Color(0xFF2A323C)

// Eye-Comfort Warm Light Mode Surfaces
val LightCanvas = Color(0xFFF5F6F8)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceHigh = Color(0xFFEDF0F3)
val LightSurfaceHighest = Color(0xFFE3E8EE)
val LightOutline = Color(0xFFD8DEE6)
val LightTextPrimary = Color(0xFF1F252D)
val LightTextSecondary = Color(0xFF5A6676)
val LightAccentTeal = Color(0xFF2E8B82)
val LightAccentTealContainer = Color(0xFFD7ECEA)
val LightCoralRed = Color(0xFFD15B66)
val LightCoralRedContainer = Color(0xFFFCE7E9)

// Text Hierarchy (Calm Off-White & Muted Slate)
val TextPrimary = Color(0xFFE6EAF0)
val TextSecondary = Color(0xFF94A0B0)
val TextMuted = Color(0xFF7D8A9A)

// Calm Primary Accent Palette Options (default: Muted Teal-Sage)
val EmeraldMint = Color(0xFF4DB6AC)
val EmeraldMintContainer = Color(0xFF1B3A38)
val CobaltBlue = Color(0xFF6BA4E8)
val CobaltBlueContainer = Color(0xFF1C2E42)
val CyberViolet = Color(0xFF9E8CE0)
val CyberVioletContainer = Color(0xFF292440)
val SolarAmber = Color(0xFFE0A96D)
val SolarAmberContainer = Color(0xFF362A1D)
val CoralRed = Color(0xFFE06C75)
val CoralRedContainer = Color(0xFF3B2225)

// Soft Pastel File Category Colors
val CatFolder = Color(0xFF73A9AD)
val CatVideo = Color(0xFF6BA4E8)
val CatImage = Color(0xFF63B995)
val CatAudio = Color(0xFFE0A96D)
val CatDocument = Color(0xFF9E8CE0)
val CatPdf = Color(0xFF9E8CE0)
val CatArchive = Color(0xFFC98BB9)
val CatApk = Color(0xFF5FB3B3)
val CatDownload = Color(0xFF73A9AD)
val CatCode = Color(0xFF6BA4E8)
val CatOther = Color(0xFF94A0B0)

// Calm Syntax Highlighting Colors
val SyntaxKeyword = Color(0xFFC98BB9)
val SyntaxString = Color(0xFF63B995)
val SyntaxNumber = Color(0xFFE0A96D)
val SyntaxComment = Color(0xFF7D8A9A)
val SyntaxTag = Color(0xFF6BA4E8)
val SyntaxAttr = Color(0xFF9E8CE0)
val SyntaxKey = Color(0xFF5FB3B3)

enum class OmniAccent(val label: String, val primary: Color, val container: Color) {
    EMERALD("Sage Teal", EmeraldMint, EmeraldMintContainer),
    COBALT("Soft Blue", CobaltBlue, CobaltBlueContainer),
    VIOLET("Soft Violet", CyberViolet, CyberVioletContainer),
    CORAL("Soft Coral", CoralRed, CoralRedContainer),
    AMBER("Warm Amber", SolarAmber, SolarAmberContainer)
}
