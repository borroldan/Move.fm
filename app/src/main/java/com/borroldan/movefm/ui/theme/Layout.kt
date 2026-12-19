package com.borroldan.movefm.ui.theme

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The widest a single column of cards grows; wider screens centre it (or use two columns). */
val ReadableWidth = 640.dp

/** Width at which a page shows its cards in two columns (a phone on its side, a tablet). */
val TwoColumnWidth = 700.dp

/** Centres the content and keeps it at most [max] wide, so lines stay readable on wide screens. */
fun Modifier.readableWidth(max: Dp = ReadableWidth): Modifier =
    fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = max)
