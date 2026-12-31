package io.github.treefinderer.weather.calc

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The website's words for the chat assistant (`chat.js` and `index.html`). */
object ChatText {
    const val TITLE = "Ask Weather Insights"
    const val GREETING_SIGNED_OUT = "Ask me about Weather Insights. Sign in to ask about your cities."
    const val GREETING_SIGNED_IN = "Ask me about Weather Insights or your cities' history."
    const val THINKING = "Thinking…"
    const val UNAVAILABLE = "The assistant is unavailable right now, try later."
    const val BUSY = "The assistant is busy today, try again tomorrow."
    const val FIELD = "Ask a question"
    const val FIELD_NAME = "Your question"
    const val NOTE = "Answers are AI-generated and may be wrong."
    const val CREDIT = "Powered by Cloudflare Workers AI · Built with Llama"

    /** The most characters of a question. */
    const val QUESTION_LENGTH = 500

    fun limit(resetsAt: Instant?, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val time = resetsAt?.atZone(zone)?.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)) ?: "midnight UTC"
        return "You've used today's 5 questions. You can ask again at $time."
    }

    fun left(questions: Int) = "$questions ${if (questions == 1) "question" else "questions"} left today"

    /** What the field takes of [text]: one line, and never half of a character that is two in Java. */
    fun question(text: String): String {
        val line = text.replace(Regex("[\r\n]+"), " ")
        val cut = line.take(QUESTION_LENGTH)
        return if (cut.length < line.length && cut.last().isHighSurrogate()) cut.dropLast(1) else cut
    }
}
