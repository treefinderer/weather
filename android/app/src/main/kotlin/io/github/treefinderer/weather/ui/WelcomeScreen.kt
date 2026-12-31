package io.github.treefinderer.weather.ui

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.treefinderer.weather.R
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val DEMO_FAILED = "The demo isn't available right now. Please try again later."

/** The website's front page at phone size. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WelcomeScreen(
    ui: SignInUi,
    onSignIn: () -> Unit,
    onDemo: () -> Unit,
    onGetStarted: () -> Unit,
    onAbout: () -> Unit,
    onLink: (String) -> Unit,
) = Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    val page = MaterialTheme.colorScheme.background
    val card = MaterialTheme.colorScheme.surface
    TopBar(BarActions(onSignIn = onSignIn, signInEnabled = !ui.busy))
    CompositionLocalProvider(LocalBringIntoViewSpec provides focusAbove(0)) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Band(card) { fit ->
                Title(WelcomeContent.TITLE, WxTheme.heroTitle)
                Paragraph(WelcomeContent.TEXT, Modifier.padding(top = 12.dp, bottom = 24.dp).widthIn(max = 640.dp))
                FilledAction("Get started", onGetStarted, enabled = !ui.busy)
                Spacer(Modifier.height(16.dp))
                OutlinedAction(if (ui.openingDemo) "Loading the demo…" else "Explore a demo account", onDemo, enabled = !ui.busy)
                if (ui.demoFailed) ErrorText(DEMO_FAILED, Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(if (fit == Fit.WIDE) 40.dp else 32.dp))
                Picture(WelcomeContent.HERO)
            }
            WelcomeContent.FEATURES.forEachIndexed { i, feature ->
                Band(if (i % 2 == 0) page else card) { fit ->
                    if (fit == Fit.WIDE) {
                        Row(horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) {
                            val picture = @Composable { Box(Modifier.weight(1f)) { FeaturePicture(feature) } }
                            if (i % 2 == 0) picture()
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { FeatureText(feature, onLink) }
                            if (i % 2 == 1) picture()
                        }
                    } else {
                        // Text first: two pictures in a row, from the hero on, would leave a gap that looks like a mistake.
                        FeatureText(feature, onLink)
                        Spacer(Modifier.height(20.dp))
                        FeaturePicture(feature)
                    }
                }
            }
            Band(page) {
                Title(WelcomeContent.STEPS_TITLE, WxTheme.bandTitle)
                WelcomeContent.STEPS.forEachIndexed { i, step -> StepItem(i + 1, step) }
            }
            Band(card, last = true) {
                Image(painterResource(R.drawable.ic_logo), null, Modifier.size(64.dp))
                Spacer(Modifier.height(16.dp))
                Title(WelcomeContent.CLOSING_TITLE, WxTheme.bandTitle)
                Paragraph(WelcomeContent.CLOSING_TEXT, Modifier.padding(top = 8.dp, bottom = 24.dp))
                FilledAction("Get started", onGetStarted, enabled = !ui.busy)
                FlowRow(Modifier.padding(top = 8.dp), Arrangement.Center) {
                    TextAction("Sign in", onSignIn, enabled = !ui.busy)
                    TextAction("About", onAbout, enabled = !ui.busy)
                }
            }
        }
    }
}

/** A full-width stripe with its content centred. The [last] one reaches under the navigation bar. */
@Composable
private fun Band(color: Color, last: Boolean = false, content: @Composable ColumnScope.(Fit) -> Unit) {
    val sides = WindowInsetsSides.Horizontal
    BoxWithConstraints(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxWidth()
            .background(color)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(if (last) sides + WindowInsetsSides.Bottom else sides))
            .padding(horizontal = 16.dp, vertical = 40.dp),
    ) {
        val column = min(maxWidth, WIDEST)
        Column(Modifier.widthIn(max = WIDEST).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            content(Fit.of(column, LocalDensity.current.fontScale))
        }
    }
}

private val WIDEST: Dp = 980.dp

@Composable
private fun Title(text: String, style: TextStyle) =
    Text(text, Modifier.semantics { heading() }, textAlign = TextAlign.Center, style = style, color = MaterialTheme.colorScheme.onBackground)

@Composable
private fun Paragraph(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Small(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun FeatureText(feature: Feature, onLink: (String) -> Unit) {
    Text(feature.eyebrow, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(4.dp))
    Title(feature.title, WxTheme.bandTitle)
    Paragraph(feature.text, Modifier.padding(top = 8.dp))
    if (feature.credit.isNotEmpty()) Credit(feature.credit, onLink)
    feature.badge?.let {
        Text(
            it, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
            modifier = Modifier
                .padding(top = 16.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** Text and links on one or more lines. Each link is a control of its own, tall enough to tap. */
@Composable
private fun Credit(parts: List<Any>, onLink: (String) -> Unit) = FlowRow(
    Modifier.padding(top = 4.dp), Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically,
) {
    val style = MaterialTheme.typography.bodyMedium
    parts.forEach { part ->
        if (part is Link) {
            Box(
                Modifier.focusRing(MaterialTheme.shapes.small).clickable(role = Role.Button) { onLink(part.address) }.heightIn(min = 48.dp),
                Alignment.Center,
            ) { Text(part.text, style = style, color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline) }
        } else {
            Text(part.toString(), style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StepItem(number: Int, step: Step) = Column(
    Modifier.padding(top = 24.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally,
) {
    Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), Alignment.Center) {
        Text("$number", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
    Text(step.title, Modifier.padding(top = 8.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    Paragraph(step.text)
}

/** The website's screenshot, or its webcam drawing, which says nothing. */
@Composable
private fun FeaturePicture(feature: Feature) =
    if (feature.shot != null) Picture(feature.shot) else Image(painterResource(R.drawable.feature_webcam), null, Modifier.framed(4 / 3f), contentScale = ContentScale.Crop)

/** Holds its place from the start, and its pixels only while it is near the screen. */
@Composable
private fun Picture(shot: Shot) = BoxWithConstraints {
    val assets = LocalContext.current.assets
    val width = constraints.maxWidth
    var near by remember { mutableStateOf(false) }
    val picture by produceState<ImageBitmap?>(null, shot.file, width, near) {
        value = if (near) withContext(Dispatchers.IO) { assets.picture(shot.file, width) } else null
    }
    // Merged, because the cropped image counts as something inside: without it this is a group, not a stop for a screen reader.
    Box(
        Modifier.nearScreen { near = it }.framed(shot.aspect).semantics(mergeDescendants = true) {
            contentDescription = shot.alt
            role = Role.Image
        },
    ) {
        picture?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun Modifier.framed(aspect: Float): Modifier {
    val shape = MaterialTheme.shapes.medium
    val sized = fillMaxWidth().aspectRatio(aspect).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
    return if (WxTheme.colors.dark) sized.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape) else sized
}

/** Decodes no more pixels than [width] needs, to a power of two. Null when the picture can't be read. */
private fun AssetManager.picture(file: String, width: Int): ImageBitmap? = try {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open("shots/$file").use { BitmapFactory.decodeStream(it, null, options) }
    options.inSampleSize = generateSequence(1) { it * 2 }.first { options.outWidth / (it * 2) < width }
    options.inJustDecodeBounds = false
    open("shots/$file").use { BitmapFactory.decodeStream(it, null, options) }?.also(Bitmap::prepareToDraw)?.asImageBitmap()
} catch (_: IOException) {
    null
}
