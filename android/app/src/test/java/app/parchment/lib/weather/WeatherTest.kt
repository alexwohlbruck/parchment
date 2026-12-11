package app.parchment.lib.weather

import app.parchment.types.AirQuality
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherUnitsTest {
    @Test fun temperatureRoundsAndConverts() {
        assertEquals(8, displayTemperature(8.4, imperial = false))
        assertEquals(32, displayTemperature(0.0, imperial = true))
        assertEquals(-40, displayTemperature(-40.0, imperial = true))
        assertNull(displayTemperature(Double.NaN, imperial = false))
        assertEquals("–°", degrees(null, imperial = false))
    }

    @Test fun windAndVisibility() {
        assertEquals(15, displayWindSpeed(6.71, imperial = true))
        assertEquals(24, displayWindSpeed(6.71, imperial = false))
        assertEquals("10", displayVisibility(10_000.0, imperial = false))
        assertEquals("6.2", displayVisibility(10_000.0, imperial = true))
    }

    @Test fun compassPointWrapsAtNorth() {
        assertEquals("NNW", compassPoint(331.0))
        assertEquals("N", compassPoint(355.0))
        assertEquals("E", compassPoint(90.0))
    }
}

class WeatherGlyphTest {
    @Test fun picksByConditionDescriptionAndNight() {
        assertEquals(WeatherGlyph.Cloud, WeatherGlyph.of("Clouds", "overcast clouds", "04n"))
        assertEquals(WeatherGlyph.CloudMoon, WeatherGlyph.of("Clouds", "few clouds", "02n"))
        assertEquals(WeatherGlyph.SunRain, WeatherGlyph.of("Rain", "light rain", "10d"))
        assertEquals(WeatherGlyph.Rain, WeatherGlyph.of("Rain", "light rain", "10n"))
        assertEquals(WeatherGlyph.Sleet, WeatherGlyph.of("Rain", "freezing rain", "13d"))
        assertEquals(WeatherGlyph.Snowflake, WeatherGlyph.of("Snow", "heavy snow", "13d"))
        assertEquals(WeatherGlyph.Thunderstorm, WeatherGlyph.of("Thunderstorm", "thunderstorm with rain", "11d"))
        assertEquals(WeatherGlyph.Fog, WeatherGlyph.of("Smoke", "smoke", "50d"))
        assertEquals(WeatherGlyph.Moon, WeatherGlyph.of("Clear", "clear sky", "01n"))
    }
}

class WeatherRefreshTest {
    private val here = Coordinates(40.71, -74.0)
    private val now = 1_000_000_000L

    @Test fun waitsForZoomNine() {
        assertFalse(shouldFetchWeather(null, here, 8.9, now))
        assertTrue(shouldFetchWeather(null, here, 9.0, now))
    }

    @Test fun keepsAFreshNearbyReading() {
        val taken = WeatherTaken(here, now)
        assertFalse(shouldFetchWeather(taken, Coordinates(40.8, -74.0), 12.0, now + 60_000))
        assertTrue(shouldFetchWeather(taken, here, 12.0, now + 601_000))
        assertTrue(shouldFetchWeather(taken, Coordinates(41.0, -74.0), 12.0, now + 60_000))
    }

    @Test fun airQualityFallsBackToTheSeverityWord() {
        val quality = AirQuality(standard = "us_epa", index = 120.0, severity = 3, dominant = "pm2_5")
        assertEquals("weather.aqi.categories.us_epa.3", aqiCategoryKey(quality) { true })
        assertEquals("weather.aqi.levels.3", aqiCategoryKey(quality) { false })
        assertEquals("weather.aqi.levels.6", aqiLevelKey(9))
    }
}
