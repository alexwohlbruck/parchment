package app.parchment.components.weather

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.i18n.stringId
import app.parchment.lib.weather.aqiCategoryKey
import app.parchment.lib.weather.compassPoint
import app.parchment.lib.weather.degrees
import app.parchment.lib.weather.displayTemperature
import app.parchment.lib.weather.displayVisibility
import app.parchment.lib.weather.displayWindSpeed
import app.parchment.types.AirQuality
import app.parchment.types.WeatherData
import java.time.Instant
import java.util.Date
import kotlin.math.roundToInt

private data class Reading(val title: String, @param:DrawableRes val icon: Int, val value: String)

/** `WeatherDetailsDialog.vue`: the conditions now, air quality, the other readings and the sun's times. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherDetailsSheet(weather: WeatherData, imperial: Boolean, onDismiss: () -> Unit) {
    val t = rememberTranslate()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(
                    weather.locationName?.takeIf { it.isNotEmpty() } ?: t("weather.title"),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(t("weather.subtitle"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Now(weather, imperial, Modifier.padding(horizontal = 24.dp, vertical = 16.dp))
            weather.airQuality?.let { quality ->
                HorizontalDivider(Modifier.padding(horizontal = 24.dp))
                AirQualityRow(quality, Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
            }
            val rows = readings(weather, imperial, t::invoke) + sunTimes(weather)
            if (rows.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 24.dp))
            rows.forEach { ReadingRow(it) }
        }
    }
}

@Composable
private fun Now(weather: WeatherData, imperial: Boolean, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(painterResource(weatherGlyph(weather).icon), contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(degrees(weather.temperature, imperial), style = MaterialTheme.typography.displaySmall)
            Text(
                weather.conditionDescription.replaceFirstChar { it.titlecase() },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val high = displayTemperature(weather.temperatureMax, imperial)
            val low = displayTemperature(weather.temperatureMin, imperial)
            if (high != null && low != null) {
                Text("H: $high°  L: $low°", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AirQualityRow(quality: AirQuality, modifier: Modifier) {
    val t = rememberTranslate()
    val resources = LocalResources.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(painterResource(R.drawable.ic_airwave), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t("weather.airQuality"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(t(aqiCategoryKey(quality) { resources.stringId(it) != null }), style = MaterialTheme.typography.titleMedium)
            Text(
                listOf(
                    quality.index.roundToInt().toString(),
                    t("weather.aqi.standards.${quality.standard}"),
                    "${t("weather.aqi.dominant")}: ${t("weather.aqi.pollutants.${quality.dominant}")}",
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                quality.stationName?.let { "OpenAQ · $it" } ?: "OpenAQ",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        AqiDot(quality.severity, 10)
    }
}

@Composable
private fun ReadingRow(reading: Reading) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(painterResource(reading.icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
        Text(reading.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(reading.value, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The web leaves out a reading that's missing or zero; cloudiness shows at zero. */
private fun readings(weather: WeatherData, imperial: Boolean, t: (String) -> String): List<Reading> {
    fun Double?.present() = this?.takeIf { it != 0.0 }
    val unit = if (imperial) "°F" else "°C"
    return buildList {
        displayTemperature(weather.temperatureFeelsLike.present(), imperial)?.let {
            add(Reading(t("weather.feelsLike"), R.drawable.ic_thermostat, "$it$unit"))
        }
        weather.humidity.present()?.let { add(Reading(t("weather.humidity"), R.drawable.ic_humidity_percentage, "${it.roundToInt()}%")) }
        weather.windSpeed.present()?.let { speed ->
            val value = "${displayWindSpeed(speed, imperial)} ${t("guidance.units.${if (imperial) "mph" else "kmh"}")}"
            val direction = weather.windDirection.present()?.let { " ${compassPoint(it)}" }.orEmpty()
            add(Reading(t("weather.wind"), R.drawable.ic_air, value + direction))
        }
        weather.visibility.present()?.let {
            add(Reading(t("weather.visibility"), R.drawable.ic_visibility, "${displayVisibility(it, imperial)} ${t("guidance.units.${if (imperial) "mi" else "km"}")}"))
        }
        weather.pressure.present()?.let { add(Reading(t("weather.pressure"), R.drawable.ic_compress, "${it.roundToInt()} hPa")) }
        weather.cloudiness?.let { add(Reading(t("weather.cloudiness"), R.drawable.ic_cloud, "${it.roundToInt()}%")) }
    }
}

@Composable
private fun sunTimes(weather: WeatherData): List<Reading> {
    val t = rememberTranslate()
    val format = android.text.format.DateFormat.getTimeFormat(LocalContext.current)
    fun time(iso: String?) = iso?.let { runCatching { format.format(Date.from(Instant.parse(it))) }.getOrNull() }
    return listOfNotNull(
        time(weather.sunrise)?.let { Reading(t("weather.sunrise"), R.drawable.ic_wb_twilight, it) },
        time(weather.sunset)?.let { Reading(t("weather.sunset"), R.drawable.ic_nights_stay, it) },
    )
}
