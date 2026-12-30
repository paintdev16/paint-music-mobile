package com.example.paintmusic.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

@Composable
internal fun <T> HomeShelf(
    title: String,
    media: List<T>,
    id: (T) -> String,
    card: @Composable (T) -> Unit,
) {
    Column {
        HomeSectionTitle(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(media, key = id) { card(it) }
        }
    }
}

@Composable
internal fun HomeSectionTitle(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val titleStyle = MaterialTheme.typography.titleLarge
    val sectionName: @Composable (Modifier) -> Unit = { modifier ->
        Text(
            title,
            style = titleStyle,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = modifier.semantics { heading() },
        )
    }
    if (actionLabel == null || onAction == null) {
        sectionName(Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 12.dp))
        return
    }

    val labelStyle = MaterialTheme.typography.labelLarge
    val measurer = rememberTextMeasurer()
    val action: @Composable (Modifier) -> Unit = { modifier ->
        TextButton(onClick = onAction, modifier = modifier) { Text(actionLabel, style = labelStyle) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp)) {
        val titleWidth = measurer.measure(title, titleStyle, softWrap = false).size.width
        val labelWidth = measurer.measure(actionLabel, labelStyle, softWrap = false).size.width
        val actionPadding = with(LocalDensity.current) { 40.dp.roundToPx() }
        if (titleWidth + labelWidth + actionPadding > constraints.maxWidth) {
            Column(Modifier.fillMaxWidth()) {
                sectionName(Modifier.padding(top = 10.dp))
                action(Modifier.align(Alignment.End))
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                sectionName(Modifier.weight(1f))
                action(Modifier)
            }
        }
    }
}
