package de.meinpanel.arena

import org.junit.Assert.*
import org.junit.Test

// Coordinates, identifiers and short links below are synthetic parser fixtures, not real destinations.
class TargetInputTest {
    @Test fun sharedPairStaysLocalAndLeavesNameForUser() {
        val input = SharedMapsText("fixture", "12.3456789, -45.6789123", "")
        val result = MapsShareImport.preview(input)
        assertTrue(result.navigation.hasPoint)
        assertEquals("", result.name)
        assertFalse(MapsShareImport.needsResolution(input))
    }
    @Test fun pasteAndReload() {
        val result = TargetInput.parse(" 12.3456789, -45.6789123 ").point!!
        assertEquals("12.3456789,-45.6789123", result.coordinates)
        assertEquals(result, decodeNavigation(result.encode()))
    }
    @Test fun negativeAndBoundaries() {
        assertEquals(-90.0, TargetInput.parse(" -90, -180 ").point!!.latitude!!, 0.0)
        assertEquals(180.0, TargetInput.parse("+90,+180").point!!.longitude!!, 0.0)
    }
    @Test fun invalidAndAmbiguousAreNotAddresses() {
        listOf("91,10", "47,-181", "NaN,10", "47,5,10,6", "47.5;10.6", "47.5 10.6",
            "47e1,10", "47,", "47° 10°", "47.5N,10.6E", "−90,180", "47.5").forEach {
            assertNotNull(it, TargetInput.parse(it).error)
            assertNull(TargetInput.parse(it).point)
        }
    }
    @Test fun ordinaryAddresses() {
        listOf("Deutsches Museum, München", "Berlin Hauptbahnhof", "Stadtbibliothek Stuttgart").forEach {
            assertNull(TargetInput.parse(it).error)
            assertNull(TargetInput.parse(it).point)
        }
    }
    @Test fun linksNeverBecomeAddressSearches() {
        assertNotNull(TargetInput.parse("https://maps.app.goo.gl/SYNTHETIC_TEST_LINK").error)
    }
    @Test fun coordinateAddressCoordinateAndNameImageEdits() {
        val point = TargetInput.parse("12.3456789,-45.6789123").point!!
        val target = de.meinpanel.arena.car.Destination("stable", "Name", "", navigation = point)
        assertEquals(point, target.copy(name="Changed", image="example.png").navigation)
        val address = target.copy(address="Berlin", navigation=TargetInput.parse("Berlin").point ?: NavigationTarget())
        assertFalse(address.navigation.hasPoint)
        assertTrue(address.copy(navigation=TargetInput.parse("12.3456789,-45.6789123").point!!).navigation.hasPoint)
    }
}
