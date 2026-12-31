package io.github.treefinderer.weather.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test
    fun `the phone's own zone, and the line under the field`() {
        assertEquals("Europe/Oslo", deviceZone("Europe/Oslo"))
        assertEquals("UTC", deviceZone("GMT"))
        assertNull(zoneHint("Europe/Oslo", null, "Europe/Oslo"))
        assertEquals(ZoneHint("This isn't this device's timezone (America/New York).", true), zoneHint("Europe/Oslo", null, "America/New_York"))
        assertEquals(ZoneHint(EmailText.unknownZone("Mars/Base"), false), zoneHint("Europe/Oslo", "Mars/Base", "Europe/Oslo"))
    }
}
