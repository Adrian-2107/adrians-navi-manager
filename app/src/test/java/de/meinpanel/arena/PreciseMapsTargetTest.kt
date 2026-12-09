package de.meinpanel.arena

import org.junit.Assert.*
import org.junit.Test

// Coordinates, identifiers and short links below are synthetic parser fixtures, not real destinations.
class PreciseMapsTargetTest {
    @Test fun metadataRoundTripAndLegacyDefault() {
        val point = NavigationTarget(12.3456789,-45.6789123,"SYNTHETIC_PLACE_ID_NOT_FOR_NAVIGATION",
            "https://maps.app.goo.gl/SYNTHETIC_TEST_LINK", "Maps-place-Marker")
        assertEquals(point, decodeNavigation(point.encode()))
        assertEquals(NavigationTarget(), decodeNavigation(null))
        assertFalse(decodeNavigation("""{"latitude":999,"longitude":10}""").hasPoint)
    }
    @Test fun parkingMarkerNotCamera() {
        val result = PreciseMapsTarget.parse("https://www.google.com/maps/place/Parkplatz/@12.34,-45.67,15.2z/data=!4m6!3m5!1s0x1234:0x5678!8m2!3d12.3456789!4d-45.6789123!16s%2Fg%2Fsynthetic_fixture")
        assertEquals("12.3456789,-45.6789123", result.coordinates)
        assertNull(result.placeId) // hex CID and /g/ token are NOT genuine Place IDs.
    }
    @Test fun addressRemainsText() {
        assertFalse(PreciseMapsTarget.parse("https://www.google.com/maps/search/?api=1&query=Berlin+Hauptbahnhof").hasPoint)
    }
    @Test fun explicitPoint() {
        assertEquals("47.5,10.6", PreciseMapsTarget.parse("https://www.google.com/maps/search/?api=1&query=47.5,10.6").coordinates)
    }
    @Test fun routeUsesDestinationOnly() {
        val result = PreciseMapsTarget.parse("https://www.google.com/maps/dir/?api=1&origin=48,11&waypoints=49,12&destination=47.5,10.6")
        assertEquals("47.5,10.6", result.coordinates)
    }
    @Test fun cameraIsNotTarget() {
        assertFalse(PreciseMapsTarget.parse("https://www.google.com/maps/@47.5,10.6,15z?center=47.5,10.6").hasPoint)
    }
    @Test fun conflictsAndInvalidCoordinates() {
        assertFalse(PreciseMapsTarget.parse("https://www.google.com/maps/search/?query=47,10&q=48,11").hasPoint)
        assertFalse(PreciseMapsTarget.parse("https://www.google.com/maps/search/?query=100,10").hasPoint)
        assertNull(PreciseMapsTarget.pair("NaN,10"))
    }
    @Test fun routeMarkerNotGuessed() {
        assertFalse(PreciseMapsTarget.parse("https://www.google.com/maps/dir/Start/End/data=!8m2!3d47.5!4d10.6").hasPoint)
    }
    @Test fun oldManualTargetsRemainUsable() {
        val target = de.meinpanel.arena.car.Destination("id","Name","Berlin Hauptbahnhof", image="example.png")
        assertFalse(target.navigation.hasPoint)
        assertEquals(target.navigation, target.copy(name="Other").navigation)
    }
}
