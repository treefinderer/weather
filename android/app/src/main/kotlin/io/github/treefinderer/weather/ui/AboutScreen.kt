package io.github.treefinderer.weather.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.treefinderer.weather.calc.PictureText
import io.github.treefinderer.weather.calc.WebcamText

private val LINKS = listOf(
    "Open-Meteo" to "https://open-meteo.com/",
    "MET Norway" to "https://api.met.no/",
    "Copernicus Atmosphere Monitoring Service" to "https://atmosphere.copernicus.eu/",
    "E.U. Copernicus Marine Service" to "https://marine.copernicus.eu/",
    "GeoNames" to "https://www.geonames.org/",
    "CC BY 4.0" to "https://creativecommons.org/licenses/by/4.0/",
    "NASA GIBS / EOSDIS" to "https://www.earthdata.nasa.gov/gibs",
) + WebcamText.CREDIT_LINKS + listOf(
    "Source code on GitHub" to "https://github.com/treefinderer/weather",
)

@Composable
fun AboutScreen(onBack: () -> Unit, onLink: (String) -> Unit) = Page(BarActions(onBack = onBack), rememberScrollState()) {
    Spacer(Modifier.height(16.dp))
    ScreenTitle("About")
    Spacer(Modifier.height(12.dp))
    WxCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 16.dp)) {
            val body = MaterialTheme.typography.bodyLarge
            Text(
                "Weather data from Open-Meteo and MET Norway. Weather Insights records past readings; it doesn't forecast.",
                Modifier.padding(horizontal = 16.dp), style = body,
            )
            listOf(
                "Air quality from Open-Meteo (CC BY 4.0), using Copernicus Atmosphere Monitoring Service data.",
                "Sea temperature from Open-Meteo Marine (CC BY 4.0), generated using E.U. Copernicus Marine Service information.",
                "City search from Open-Meteo, using GeoNames data (CC BY 4.0).",
                PictureText.CREDIT + ".",
                "${WebcamText.CREDIT} windy.com - add new webcam.",
                "Average is calculated by this app.",
            ).forEach { Text(it, Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp), style = body) }
            HorizontalDivider(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            LINKS.forEach { (name, address) ->
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRing(RectangleShape, inside = true)
                        .clickable(role = Role.Button) { onLink(address) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(name, style = body, color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
                }
            }
        }
    }
}
