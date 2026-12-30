package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Pure OLED Dark Surfaces
val OledBlack = Color(0xFF000000)
val OledSurface = Color(0xFF0B0E14)
val OledSurfaceContainer = Color(0xFF121720)
val OledSurfaceHigh = Color(0xFF1A212D)
val OledSurfaceHighest = Color(0xFF232C3B)
val OledOutline = Color(0xFF273142)
val OledOutlineVariant = Color(0xFF1C2330)

// Text Hierarchy
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)
val TextMuted = Color(0xFF64748B)

// Primary Accent Palette Options
val EmeraldMint = Color(0xFF00E5A3)
val EmeraldMintContainer = Color(0xFF003B29)
val CobaltBlue = Color(0xFF3B9EFF)
val CobaltBlueContainer = Color(0xFF0D2D4F)
val CyberViolet = Color(0xFFA78BFA)
val CyberVioletContainer = Color(0xFF2A1D4D)
val SolarAmber = Color(0xFFFFB020)
val SolarAmberContainer = Color(0xFF3D2900)
val CoralRed = Color(0xFFFF5C6C)
val CoralRedContainer = Color(0xFF3F1117)

// Semantic File Category Colors
val CatFolder = Color(0xFFFFB020)
val CatVideo = Color(0xFFFF5C6C)
val CatImage = Color(0xFF14B8A6)
val CatAudio = Color(0xFFA78BFA)
val CatDocument = Color(0xFF60A5FA)
val CatPdf = Color(0xFFFB7185)
val CatArchive = Color(0xFF06B6D4)
val CatApk = Color(0xFF10B981)
val CatCode = Color(0xFF38BDF8)
val CatOther = Color(0xFF94A3B8)

// Syntax Highlighting Colors
val SyntaxKeyword = Color(0xFFFF79C6)
val SyntaxString = Color(0xFF00E5A3)
val SyntaxNumber = Color(0xFFFFB86C)
val SyntaxComment = Color(0xFF6272A4)
val SyntaxTag = Color(0xFF3B9EFF)
val SyntaxAttr = Color(0xFFA78BFA)
val SyntaxKey = Color(0xFF7DD3FC)

enum class OmniAccent(val label: String, val primary: Color, val container: Color) {
    EMERALD("Emerald", EmeraldMint, EmeraldMintContainer),
    COBALT("Ocean Blue", CobaltBlue, CobaltBlueContainer),
    VIOLET("Violet", CyberViolet, CyberVioletContainer),
    CORAL("Coral", CoralRed, CoralRedContainer),
    AMBER("Amber", SolarAmber, SolarAmberContainer)
}
