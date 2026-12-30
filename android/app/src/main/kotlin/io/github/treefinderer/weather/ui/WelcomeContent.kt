package io.github.treefinderer.weather.ui

/** One of the website's pictures, packed by the build from assets/shots. [alt] is what a screen reader says. */
data class Shot(val file: String, val alt: String, val aspect: Float = 4 / 3f)

data class Link(val text: String, val address: String)

/**
 * One feature of the website's front page. Without a [shot] it shows the webcam drawing. [credit] is text and links in
 * order. [badge] is set while the app doesn't have the feature yet.
 */
data class Feature(
    val eyebrow: String,
    val title: String,
    val text: String,
    val shot: Shot?,
    val credit: List<Any> = emptyList(),
    val badge: String? = null,
)

data class Step(val title: String, val text: String)

/** The words and pictures of `screen-landing` in the website's index.html. A test compares them. */
object WelcomeContent {
    /** What a feature has until its phase of spec 0029 brings it to the app. */
    const val WEBSITE_ONLY = "On the website for now"

    const val TITLE = "Weather, remembered."
    const val TEXT = "Follow up to 10 cities and build a twice-daily weather history from two independent sources, " +
        "plus satellite pictures and live webcam views."
    val HERO = Shot(
        "hero-1920.jpg",
        "Screenshot of Weather Insights: the Your cities screen with five Nordic cities, showing Oslo's latest temperature, " +
            "with Stockholm's city card and its satellite picture beside it at phone size",
        15 / 8f,
    )

    val FEATURES = listOf(
        Feature(
            "Your cities", "Up to 10 cities. One calm list.",
            "Search for a city and add it. Weather Insights keeps a separate history for each one, in its own local time.",
            Shot(
                "feature-cities-1280.jpg",
                "Screenshot of Weather Insights: the Your cities screen with Helsinki typed into the city search and a list of " +
                    "suggestions open above the saved cities",
            ),
            badge = WEBSITE_ONLY,
        ),
        Feature(
            "Twice a day", "Recorded at 12am and 12pm.",
            "At midnight and midday local time, each city gets a reading from two independent services, Open-Meteo and MET Norway, " +
                "stored side by side. It's a record of what happened, not a forecast.",
            Shot(
                "feature-readings-1280.jpg",
                "Screenshot of Weather Insights: a city's 12am and 12pm readings from Open-Meteo and MET Norway, side by side on " +
                    "its city card at phone size",
            ),
        ),
        Feature(
            "History", "See how it really was.",
            "Browse daily readings in a table, or follow day and night temperatures on charts, from the last week to the last year. " +
                "Show everything in °C or °F.",
            Shot(
                "feature-history-1280.jpg",
                "Screenshot of Weather Insights: the History chart for Oslo over the last 30 days, with day and night temperatures, " +
                    "the satellite picture viewer and the top of the daily readings table",
            ),
        ),
        Feature(
            "From above", "Your cities, seen from space.",
            "Weather Insights saves a satellite picture of the area around each city: true color by day, infrared clouds by night. " +
                "Pictures arrive the day after. The latest one shows on your city card, and in History you can step through them " +
                "beside the chart and table.",
            Shot(
                "feature-satellite-1280.jpg",
                "Screenshot of Weather Insights: the satellite picture viewer in Copenhagen's History at phone size, with a NASA " +
                    "satellite picture of the area and Older and Newer buttons",
            ),
            credit = listOf("Imagery: ", Link("NASA GIBS / EOSDIS", "https://www.earthdata.nasa.gov/gibs")),
            badge = WEBSITE_ONLY,
        ),
        Feature(
            "Live view", "See it as it is, right now.",
            "Where a public webcam is nearby, open a live view straight from your city card, and follow the link to the camera's page. " +
                "Nothing is recorded. It's simply a window onto the moment.",
            shot = null,
            credit = listOf(
                "Webcams provided by ", Link("windy.com", "https://www.windy.com/"),
                " - ", Link("add new webcam", "https://www.windy.com/webcams/add"),
            ),
            badge = WEBSITE_ONLY,
        ),
        Feature(
            "Email", "Digests and alerts, on your schedule.",
            "Get a daily or weekly digest of your cities, and an alert when a reading goes outside, or inside, a range you set.",
            Shot(
                "feature-email-1280.jpg",
                "Screenshot of Weather Insights: the daily digest email at phone size, opening with Oslo's day and night readings",
            ),
            badge = WEBSITE_ONLY,
        ),
    )

    const val STEPS_TITLE = "How it works"
    val STEPS = listOf(
        Step("Create an account", "Sign up with your email and a password."),
        Step("Add your cities", "Search and follow up to 10."),
        Step("Watch your history grow", "Readings arrive twice a day. Check the charts, or let a digest bring them to you."),
    )

    const val CLOSING_TITLE = "Start your weather history today."
    const val CLOSING_TEXT = "Your first readings arrive at the next 12am or 12pm in each city."
}
