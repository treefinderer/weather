package io.github.treefinderer.weather.calc

import io.github.treefinderer.weather.model.City
import io.github.treefinderer.weather.model.Part
import io.github.treefinderer.weather.model.Picture
import io.github.treefinderer.weather.model.Pictures
import io.github.treefinderer.weather.model.Slot
import java.time.LocalDate

/** The words of `Wx.pic` in the website's common.js, and of the picture messages in cities.js and history.js. */
object PictureText {
    const val CREDIT = "Imagery: NASA GIBS / EOSDIS"
    const val UNAVAILABLE = "Picture unavailable"
    const val NOT_YET = "No satellite picture yet"

    /** "Infrared · Night (12am), Oct 25 · Imagery: NASA GIBS / EOSDIS". */
    fun caption(picture: Picture) = "${if (picture.isInfrared) "Infrared" else "True color"} · ${Moment(picture.date, picture.slot).label} · $CREDIT"

    /** What a screen reader says for a picture. */
    fun description(picture: Picture, city: String) = "Satellite picture of the area around $city, " +
        "${if (picture.isInfrared) "infrared clouds" else "true color"}, ${Moment(picture.date, picture.slot).label}"
}

/** From the layer the picture was taken with. The slot decides only for a layer that isn't known. */
private val Picture.isInfrared: Boolean
    get() = when {
        layer.contains("TrueColor", ignoreCase = true) -> false
        layer.contains("Brightness_Temp", ignoreCase = true) || layer.contains("Infrared", ignoreCase = true) -> true
        else -> slot == Slot.NIGHT
    }

/** A place in a picture, in percent from the top left. */
data class Spot(val left: Double, val top: Double)

/** Where [city] is in the picture, or null when that isn't known or it is outside. */
fun Picture.spot(city: City): Spot? {
    val (minLat, minLon, maxLat, maxLon) = box ?: return null
    val lat = city.lat ?: return null
    val lon = city.lon ?: return null
    if (maxLat <= minLat || maxLon <= minLon) return null
    val spot = Spot((lon - minLon) / (maxLon - minLon) * 100, (maxLat - lat) / (maxLat - minLat) * 100)
    return spot.takeIf { it.left in 0.0..100.0 && it.top in 0.0..100.0 }
}

/** A date's day or night: one step of the picture viewer, and one point of the temperature chart. */
data class Moment(val date: LocalDate, val slot: Slot) {
    /** "Night (12am), Oct 25". */
    val label: String get() = "${slot.label}, ${Format.day(date)}"
}

/** The step to open on: the newest with a picture, or the newest when there is none. */
fun defaultStep(steps: List<Moment>, pictures: Part<Pictures>): Moment? {
    val pictured = (pictures as? Part.Ready)?.value?.rows.orEmpty().map { Moment(it.date, it.slot) }.toSet()
    return steps.lastOrNull { it in pictured } ?: steps.lastOrNull()
}

/**
 * The picture viewer on one [step], as `renderPicture` in the website's history.js. It has a [picture], or a [message] in
 * its place, or neither while the pictures load.
 */
data class Viewer(val step: Moment, val picture: Picture?, val message: String?, val older: Moment?, val newer: Moment?) {
    val caption: String get() = if (picture == null) PictureText.CREDIT else PictureText.caption(picture)
}

/** [today] is the city's date. */
fun viewer(steps: List<Moment>, step: Moment, pictures: Part<Pictures>, today: LocalDate): Viewer {
    val loaded = (pictures as? Part.Ready)?.value
    val row = loaded?.rows?.find { it.date == step.date && it.slot == step.slot }
    val picture = row?.takeIf { it.address != null && !loaded.failed }
    val message = when {
        picture != null || pictures is Part.Loading -> null
        row != null || loaded == null || loaded.failed -> PictureText.UNAVAILABLE
        step.date >= today -> "The satellite picture for ${step.label} is saved after midnight, city time."
        else -> "No satellite picture for ${step.label}"
    }
    val index = steps.indexOf(step)
    return Viewer(step, picture, message, steps.getOrNull(index - 1), steps.getOrNull(index + 1))
}

/** A city card's picture, as `syncMedia` in the website's cities.js: a [picture], a [message], or neither while it loads. */
data class CardPicture(val picture: Picture?, val message: String?)

fun cardPicture(latest: Part<Picture?>): CardPicture = when (latest) {
    is Part.Loading -> CardPicture(null, null)
    is Part.Failed, is Part.NotOffered -> CardPicture(null, PictureText.UNAVAILABLE)
    is Part.Ready -> {
        val row = latest.value
        CardPicture(row?.takeIf { it.address != null }, if (row == null) PictureText.NOT_YET else if (row.address == null) PictureText.UNAVAILABLE else null)
    }
}

/** The words and links of the website's webcam.js. */
object WebcamText {
    const val OPEN = "Live view"
    const val CLOSE = "Hide live view"
    const val NONE = "No webcam nearby"
    const val CREDIT = "Webcams provided by"

    /** Windy's terms ask for both links. */
    val CREDIT_LINKS = listOf("windy.com" to "https://www.windy.com/", "add new webcam" to "https://www.windy.com/webcams/add")
}
