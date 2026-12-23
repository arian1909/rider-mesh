package id.touring.ridermesh.navigation

import id.touring.ridermesh.ui.i18n.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConvoyRouteEngineTest {

    @Test
    fun parsesSharedGoogleMapsTextWithUrlAndProtoDestination() {
        val sharedText = "Lihat rute ke Puncak Pass\n" +
            "https://www.google.com/maps/dir/Bandung/Puncak+Pass/@-6.7024,106.9942,12z/data=!4m13!4m12!1m5!1m1!1s0x2e68!2m2!1d107.6191!2d-6.9175!1m5!1m1!1s0x2e69!2m2!1d106.9942!2d-6.7024!3d-6.7024!4d106.9942"

        val parsed = ConvoyRouteParser.parseGoogleMapsUrl(sharedText)
        val coords = requireNotNull(parsed.coordinates)
        assertEquals(-6.7024, coords.latitude, 0.0001)
        assertEquals(106.9942, coords.longitude, 0.0001)
        assertEquals("Puncak Pass", parsed.displayLabel)
    }

    @Test
    fun parsesQueryDestinationAndRawCoordinates() {
        val raw = ConvoyRouteParser.parseGoogleMapsUrl("-6.9175, 107.6191")
        assertNotNull(raw.coordinates)
        assertEquals(-6.9175, raw.coordinates!!.latitude, 0.0001)

        val apiLink = ConvoyRouteParser.parseGoogleMapsUrl(
            "https://www.google.com/maps/dir/?api=1&destination=-7.7956,110.3695&travelmode=driving"
        )
        val apiCoords = requireNotNull(apiLink.coordinates)
        assertEquals(-7.7956, apiCoords.latitude, 0.0001)
        assertEquals(110.3695, apiCoords.longitude, 0.0001)

        val atPlace = ConvoyRouteParser.parseGoogleMapsUrl(
            "https://www.google.com/maps/place/Tangkuban+Perahu/@-6.7596,107.6098,15z"
        )
        assertNotNull(atPlace.coordinates)
        assertEquals("Tangkuban Perahu", atPlace.displayLabel)
        assertEquals(-6.7596, atPlace.coordinates!!.latitude, 0.0001)
    }

    @Test
    fun parsesOsrmJsonGeometryAndTurnStepsInBothLanguages() {
        val osrmJson = """
            {
              "code": "Ok",
              "routes": [
                {
                  "distance": 4250.5,
                  "duration": 390.0,
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [[107.6191, -6.9175], [107.6150, -6.9100], [107.6098, -6.7596]]
                  },
                  "legs": [
                    {
                      "steps": [
                        {
                          "distance": 1200.0,
                          "duration": 110.0,
                          "name": "Jl. Dago",
                          "maneuver": {
                            "type": "depart",
                            "modifier": "straight",
                            "location": [107.6191, -6.9175]
                          }
                        },
                        {
                          "distance": 3050.5,
                          "duration": 280.0,
                          "name": "Jl. Setiabudi",
                          "maneuver": {
                            "type": "turn",
                            "modifier": "left",
                            "location": [107.6150, -6.9100]
                          }
                        },
                        {
                          "distance": 0.0,
                          "duration": 0.0,
                          "name": "",
                          "maneuver": {
                            "type": "arrive",
                            "location": [107.6098, -6.7596]
                          }
                        }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val route = ConvoyRouteParser.parseOsrmRouteJson(
            json = osrmJson,
            destinationName = "Tangkuban Perahu",
            destination = NavGeoPoint(-6.7596, 107.6098),
            waypoints = emptyList(),
            sourceUrl = "https://maps.app.goo.gl/test",
            language = AppLanguage.INDONESIAN
        )
        assertNotNull(route)
        assertEquals(3, route!!.polyline.size)
        assertEquals(3, route.steps.size)
        assertTrue(route.steps[1].instructionId.contains("Belok kiri"))
        assertTrue(route.steps[1].instructionEn.contains("Turn left"))
    }

    @Test
    fun parsesPhotonSearchAndNominatimListWithDistances() {
        val origin = NavGeoPoint(-6.9175, 107.6191)
        val photonJson = """
            {
              "features": [
                {
                  "geometry": { "coordinates": [107.6098, -6.7596] },
                  "properties": {
                    "name": "Tangkuban Perahu",
                    "street": "Jl. Raya Tangkuban Perahu",
                    "city": "Lembang",
                    "state": "Jawa Barat",
                    "country": "Indonesia"
                  }
                },
                {
                  "geometry": { "coordinates": [107.6098, -6.7596] },
                  "properties": {
                    "name": "Tangkuban Perahu",
                    "city": "Lembang"
                  }
                },
                {
                  "geometry": { "coordinates": [107.6191, -6.9175] },
                  "properties": {
                    "name": "Alun-Alun Bandung",
                    "city": "Bandung",
                    "state": "Jawa Barat"
                  }
                }
              ]
            }
        """.trimIndent()

        val photonResults = ConvoyRouteParser.parsePhotonSearchJson(photonJson, origin)
        assertEquals(2, photonResults.size) // deduplicated!
        assertEquals("Tangkuban Perahu", photonResults[0].name)
        assertTrue(photonResults[0].subtitle.contains("Lembang"))
        assertTrue((photonResults[0].distanceMeters ?: 0.0) > 15_000.0)

        val nominatimJson = """
            [
              {
                "lat": "-6.7024",
                "lon": "106.9942",
                "name": "Puncak Pass",
                "display_name": "Puncak Pass, Cianjur, Jawa Barat, Indonesia"
              }
            ]
        """.trimIndent()
        val nomResults = ConvoyRouteParser.parseNominatimSearchListJson(nominatimJson, origin)
        assertEquals(1, nomResults.size)
        assertEquals("Puncak Pass", nomResults[0].name)
        assertTrue(nomResults[0].subtitle.contains("Cianjur"))
    }
}
