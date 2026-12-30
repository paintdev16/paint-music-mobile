package com.example.paintmusic.core.ui

import androidx.compose.runtime.compositionLocalOf

internal val LocalTrackDurations = compositionLocalOf<Map<String, Int>> { emptyMap() }
