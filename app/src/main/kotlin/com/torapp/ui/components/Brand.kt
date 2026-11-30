package com.torapp.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.torapp.R

/** The logo's bar, which marks headings throughout the app. */
@Composable
fun BrandBar(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(width = 16.dp, height = 4.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondary),
    )
}

@Composable
fun SectionHeading(title: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrandBar()
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

/** The logo and the name, with "Player" in the accent colour. */
@Composable
fun BrandTitle(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(
            painterResource(R.drawable.ic_brand),
            contentDescription = null,
            modifier = Modifier.size(40.dp),
        )
        Text(
            buildAnnotatedString {
                append("Tor")
                withStyle(SpanStyle(color = accent)) { append("Player") }
            },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** A search box filled like a card, with an outline only while it is in use. */
@Composable
fun searchFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedBorderColor = Color.Transparent,
)
