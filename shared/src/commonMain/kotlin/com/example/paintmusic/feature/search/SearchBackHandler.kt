package com.example.paintmusic.feature.search

import androidx.compose.runtime.Composable

@Composable
internal expect fun SearchBackHandler(enabled: Boolean, onBack: () -> Unit)
