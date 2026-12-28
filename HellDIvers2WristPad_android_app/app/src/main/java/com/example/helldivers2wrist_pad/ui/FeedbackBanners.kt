package com.example.helldivers2wrist_pad.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.helldivers2wrist_pad.feedback.FeedbackEvent
import com.example.helldivers2wrist_pad.feedback.FeedbackKind
import com.example.helldivers2wrist_pad.ui.theme.Amber
import com.example.helldivers2wrist_pad.ui.theme.FailureRed
import com.example.helldivers2wrist_pad.ui.theme.MilitaryYellow
import com.example.helldivers2wrist_pad.ui.theme.NearBlack
import com.example.helldivers2wrist_pad.ui.theme.SuccessGreen
import com.example.helldivers2wrist_pad.ui.theme.Typography

private val WarningOrange = Color(0xFFFF6D00)
private val InfoBlue = Color(0xFF42A5F5)

/** Accent color per kind. Never the only signal: every banner also carries
 *  a text tag (see [tagFor]) so meaning survives color blindness / glare. */
private fun colorFor(kind: FeedbackKind): Color = when (kind) {
    FeedbackKind.INPUT_OK -> SuccessGreen
    FeedbackKind.SUCCESS -> SuccessGreen
    FeedbackKind.FAILURE -> FailureRed
    FeedbackKind.READY -> SuccessGreen
    FeedbackKind.REARM_STARTED -> Amber
    FeedbackKind.REARM_DONE -> SuccessGreen
    FeedbackKind.LAST_USE -> WarningOrange
    FeedbackKind.DEPLETED -> FailureRed
    FeedbackKind.CONNECTION_LOST -> FailureRed
    FeedbackKind.CONNECTION_RESTORED -> SuccessGreen
    FeedbackKind.UNUSED_REMINDER -> MilitaryYellow
    FeedbackKind.INFO -> InfoBlue
}

/** Short text tag shown on the banner, e.g. "READY" / "FAILURE". */
private fun tagFor(kind: FeedbackKind): String = when (kind) {
    FeedbackKind.INPUT_OK -> "INPUT OK"
    FeedbackKind.SUCCESS -> "SUCCESS"
    FeedbackKind.FAILURE -> "FAILURE"
    FeedbackKind.READY -> "READY"
    FeedbackKind.REARM_STARTED -> "REARM"
    FeedbackKind.REARM_DONE -> "REARMED"
    FeedbackKind.LAST_USE -> "LAST USE"
    FeedbackKind.DEPLETED -> "DEPLETED"
    FeedbackKind.CONNECTION_LOST -> "LINK LOST"
    FeedbackKind.CONNECTION_RESTORED -> "LINK OK"
    FeedbackKind.UNUSED_REMINDER -> "UNUSED"
    FeedbackKind.INFO -> "INFO"
}

/**
 * Non-blocking in-app feedback banners, meant to be overlaid on top of the
 * current screen (e.g. aligned to the top of a full-screen Box).
 *
 * Nothing here consumes touches except each banner's small close button:
 * there is no full-screen pointerInput and the banner body itself is not
 * clickable, so swipes/taps pass through to the screen underneath. Banners
 * disappear on their own when their TTL expires (the ViewModel prunes them
 * from [events]); the close button just dismisses one early.
 */
@Composable
fun FeedbackBannerHost(
    events: List<FeedbackEvent>,
    onDismiss: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(durationMillis = 180))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        events.forEach { event ->
            key(event.id) {
                FeedbackBanner(event = event, onDismiss = { onDismiss(event.id) })
            }
        }
    }
}

@Composable
private fun FeedbackBanner(event: FeedbackEvent, onDismiss: () -> Unit) {
    val accent = colorFor(event.kind)

    // Entry animation only (fade + slide down). Exit is handled by the host
    // column's animateContentSize collapsing when the event expires, which
    // avoids keeping dead banners around just to animate them out.
    var entered by remember(event.id) { mutableStateOf(false) }
    LaunchedEffect(event.id) { entered = true }
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "feedbackAlpha",
    )
    val offsetY by animateFloatAsState(
        targetValue = if (entered) 0f else -12f,
        animationSpec = tween(durationMillis = 180),
        label = "feedbackOffset",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .offset(y = offsetY.dp)
            .alpha(alpha)
            .background(NearBlack.copy(alpha = 0.92f))
            .border(1.dp, accent)
            .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Kind tag: colored block with explicit text, not color alone.
        Box(
            modifier = Modifier
                .background(accent)
                .padding(horizontal = 6.dp, vertical = 3.dp),
        ) {
            Text(
                text = tagFor(event.kind),
                color = NearBlack,
                fontWeight = FontWeight.Black,
                fontSize = 11.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = event.title,
                color = Color.White,
                style = Typography.bodyMedium,
                fontWeight = FontWeight.Bold,
            )
            if (event.message.isNotEmpty()) {
                Text(
                    text = event.message,
                    color = Color.White.copy(alpha = 0.75f),
                    style = Typography.bodySmall,
                )
            }
        }
        // The only touch target in the banner.
        Box(
            modifier = Modifier
                .size(40.dp)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "X", color = accent, fontWeight = FontWeight.Black, fontSize = 16.sp)
        }
    }
}
