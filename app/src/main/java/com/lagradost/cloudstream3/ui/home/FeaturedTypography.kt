package com.lagradost.cloudstream3.ui.home

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

internal fun TextStyle.resolveFeaturedTypography(
    defaultFontSizeSp: Float,
    defaultLineHeightSp: Float,
): TextStyle {
    val resolvedFont = fontSize.resolveSp(defaultFontSizeSp, defaultFontSizeSp)
    return copy(
        fontSize = resolvedFont,
        lineHeight = lineHeight.resolveSp(resolvedFont.value, defaultLineHeightSp),
    )
}

private fun TextUnit.resolveSp(relativeTo: Float, fallback: Float): TextUnit {
    val size = when {
        isSp -> value
        isEm -> value * relativeTo
        else -> fallback
    }
    return (if (size.isFinite() && size > 0f) size else fallback).sp
}
