package io.github.treefinderer.weather.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import io.github.treefinderer.weather.R
import io.github.treefinderer.weather.calc.Moment
import io.github.treefinderer.weather.calc.PictureText
import io.github.treefinderer.weather.calc.Viewer
import io.github.treefinderer.weather.calc.spot
import io.github.treefinderer.weather.data.request
import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.Picture

/** The frame of a picture and of the live view. */
internal val FrameShape = RoundedCornerShape(14.dp)

/** The open session's own. */
val LocalPictureLoader = staticCompositionLocalOf<ImageLoader> { error("No session is open") }

private enum class Shown { LOADING, READY, FAILED }

/** How one picture stands. Its address changes every hour, which matters only when the last one didn't work. */
private class PictureState(address: String?) {
    var address by mutableStateOf(address)
    var shown by mutableStateOf(Shown.LOADING)
}

/**
 * A square with the satellite [picture] and the [city]'s place on it, and its caption. Without a picture it has the
 * [message], or nothing while that isn't known yet. [credit] stands in for the caption when there is no picture.
 */
@Composable
fun CityPicture(picture: Picture?, message: String?, city: City?, modifier: Modifier = Modifier, credit: String? = null) = Column(
    modifier.widthIn(max = 400.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp),
) {
    val state = remember(picture?.path) { PictureState(picture?.address) }
    LaunchedEffect(state, picture?.address, state.shown) {
        if (state.shown == Shown.FAILED && picture?.address != state.address) {
            state.address = picture?.address
            state.shown = Shown.LOADING
        }
    }
    val failed = picture != null && state.shown == Shown.FAILED
    var near by remember { mutableStateOf(false) }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            // Once it has been near, it stays: what is off the screen keeps its place either way.
            .nearScreen { near = near || it }
            .clip(FrameShape)
            .background(WxTheme.colors.softFill),
        Alignment.Center,
    ) {
        val text = if (failed) PictureText.UNAVAILABLE else message
        if (text != null) NoPicture(text)
        if (picture != null && !failed && near) {
            val context = LocalContext.current
            AsyncImage(
                remember(state, state.address) { picture.copy(address = state.address).request(context) },
                PictureText.description(picture, city?.name?.ifEmpty { null } ?: "the city"),
                LocalPictureLoader.current,
                Modifier.fillMaxSize(),
                onSuccess = { state.shown = Shown.READY },
                onError = { state.shown = Shown.FAILED },
                contentScale = ContentScale.Crop,
            )
            val spot = remember(picture.box, city) { city?.let(picture::spot) }
            if (spot != null && state.shown == Shown.READY) {
                // From the left also where a language runs from the right, as the picture does.
                Image(
                    painterResource(R.drawable.ic_pic_marker), null,
                    Modifier.align(AbsoluteAlignment.TopLeft)
                        .absoluteOffset(maxWidth * (spot.left / 100).toFloat() - 12.dp, maxHeight * (spot.top / 100).toFloat() - 12.dp).size(24.dp),
                )
            }
        }
    }
    val caption = if (picture != null && !failed) PictureText.caption(picture) else credit
    if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** What a frame says instead of a picture. */
@Composable
fun NoPicture(text: String) = Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Icon(painterResource(R.drawable.ic_picture), null, Modifier.size(32.dp), muted)
    Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = muted)
}

/** History's pictures, one step at a time. It [speaks] the step's name when it was chosen here. */
@Composable
fun PictureViewer(viewer: Viewer, city: City?, stacked: Boolean, speaks: Boolean, wayBack: (@Composable () -> Unit)?, postcard: @Composable (Modifier) -> Unit, onStep: (Moment) -> Unit) = Column(
    Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp),
) {
    if (wayBack != null) wayBack()
    CityPicture(viewer.picture, viewer.message, city, Modifier.align(Alignment.CenterHorizontally), PictureText.CREDIT)
    val label = @Composable { modifier: Modifier ->
        Text(
            viewer.step.label, modifier.semantics { if (speaks) liveRegion = LiveRegionMode.Polite },
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
        )
    }
    val older = remember { FocusRequester() }
    val newer = remember { FocusRequester() }
    if (stacked) label(Modifier.fillMaxWidth())
    Row(Modifier.widthIn(max = 400.dp).fillMaxWidth().align(Alignment.CenterHorizontally), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        StepButton("Older", viewer.older, viewer.newer, older, newer, onStep)
        if (!stacked) label(Modifier.weight(1f).padding(horizontal = 8.dp))
        StepButton("Newer", viewer.newer, viewer.older, newer, older, onStep)
    }
    postcard(Modifier.widthIn(max = 400.dp).fillMaxWidth().align(Alignment.CenterHorizontally))
}

/** Goes to [step]. At the end it is switched off, and hands its focus to the [other] button, which leads the other way. */
@Composable
private fun StepButton(text: String, step: Moment?, back: Moment?, focus: FocusRequester, other: FocusRequester, onStep: (Moment) -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(step) {
        if (step == null && pressed && back != null) runCatching { other.requestFocus() }
        pressed = false
    }
    OutlinedAction(
        text, { pressed = true; step?.let(onStep) },
        Modifier.focusRequester(focus).focusProperties { canFocus = step != null }, enabled = step != null, spoken = "$text picture",
    )
}
