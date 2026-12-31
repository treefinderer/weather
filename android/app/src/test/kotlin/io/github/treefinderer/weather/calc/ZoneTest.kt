package io.github.treefinderer.weather.calc

import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The timezone list is the phone's own, with only the names that the server knows. */
class ZoneTest {
    private val known = listOf("UTC", "EST", "Etc/GMT+1", "SystemV/PST8", "US/Pacific", "Europe/Oslo", "America/New_York", "GMT", "Asia/Tokyo")

    @Test
    fun `only regions and UTC are offered, with the one in use`() {
        assertEquals(listOf("America/New_York", "Asia/Tokyo", "Europe/Oslo", "UTC"), zoneList("UTC", "", known))
        assertEquals(listOf("America/New_York", "Asia/Tokyo", "Europe/Oslo", "US/Pacific", "UTC"), zoneList("US/Pacific", "", known))
        assertEquals(listOf("America/New_York"), zoneList("UTC", " new y", known))
        assertEquals(listOf("America/New_York"), zoneList("UTC", "New_York", known))
        assertEquals(emptyList<String>(), zoneList("UTC", "zzz", known))
    }

    /** Every older name has the same clock as the one it stands for, so a wrong line in the list would show here. */
    @Test
    fun `older names are the same zones`() {
        val names = TimeZone.getAvailableIDs().filter { offeredZone(it) != null && offeredZone(it) != it }
        assertTrue("${names.size}", names.size > 70)
        val days = (0..104).map { Instant.parse("2025-01-01T12:00:00Z").plusSeconds(it * 7 * 86_400L) }
        names.forEach { name ->
            val new = offeredZone(name)!!
            assertTrue(new, new in TimeZone.getAvailableIDs())
            days.forEach { assertEquals("$name $new $it", ZoneId.of(new).rules.getOffset(it), TimeZone.getTimeZone(name).toZoneId().rules.getOffset(it)) }
        }
    }

    @Test
    fun `the phone's own zone, and the line under the field`() {
        assertEquals(listOf("Europe/Oslo", "America/Los_Angeles", "UTC", null, null), listOf("Europe/Oslo", "US/Pacific", "GMT", "GMT+05:00", "Etc/GMT+5").map(::offeredZone))
        assertNull(zoneHint("Europe/Oslo", null, "Europe/Oslo", "Europe/Oslo"))
        assertNull("the same by another name", zoneHint("US/Pacific", null, "America/Los_Angeles", "US/Pacific"))
        assertNull("one was chosen", zoneHint("Asia/Tokyo", "Mars/Base", null, "GMT+05:00"))
        assertNull("UTC was saved", zoneHint("UTC", "UTC", null, "GMT+05:00"))
        assertEquals(ZoneHint("This device's timezone (GMT+05:00) can't be used here. Choose one from the list.", false), zoneHint("UTC", null, null, "GMT+05:00"))
        assertEquals(ZoneHint(EmailText.neitherZone("Mars/Base", "GMT+05:00"), false), zoneHint("UTC", "Mars/Base", null, "GMT+05:00"))
        assertEquals(ZoneHint("This isn't this device's timezone (America/New York).", true), zoneHint("Europe/Oslo", null, "America/New_York", "US/Eastern"))
        assertEquals("another was chosen", ZoneHint(EmailText.otherZone("Europe/Oslo"), true), zoneHint("Asia/Tokyo", "Mars/Base", "Europe/Oslo", "Europe/Oslo"))
        assertEquals(ZoneHint(EmailText.unknownZone("Mars/Base"), false), zoneHint("Europe/Oslo", "Mars/Base", "Europe/Oslo", "Europe/Oslo"))
    }
}
