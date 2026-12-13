package com.yaz.dialer.feature.recents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yaz.dialer.core.calllog.CallKind

/**
 * What a call was, as a small round badge in its colour: set on the
 * caller's face in Recents, or alone beside a line of history. A missed
 * call not seen yet is told by its row (the name and time in bold, a dot
 * at its end), never by anything drawn outside the badge.
 */
@Composable
fun KindBadge(kind: CallKind, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    val tint = kindTint(kind)
    val ground = MaterialTheme.colorScheme.surface
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            // No rim around the badge (Suite U19): its tinted disc alone sets it off the face.
            .background(tint.copy(alpha = 0.18f).compositeOver(ground), CircleShape)
    ) {
        Icon(kindIcon(kind), contentDescription = kindLabel(kind), tint = tint, modifier = Modifier.size(size * 0.62f))
    }
}
