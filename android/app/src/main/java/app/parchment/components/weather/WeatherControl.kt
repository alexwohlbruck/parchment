package app.parchment.components.weather

import app.parchment.components.map.controls.MapControlMetrics
import app.parchment.components.ui.floatingContainer
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.ui.HoverTooltip
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.weather.WeatherGlyph
import app.parchment.lib.weather.aqiLevelKey
import app.parchment.lib.weather.aqiSeverity
import app.parchment.lib.weather.degrees
import app.parchment.lib.weather.displayTemperature
import app.parchment.stores.UnitSystem
import app.parchment.types.Coordinates
import app.parchment.types.WeatherData
import kotlinx.coroutines.delay

private const val SETTLE_MS = 500L

/** `WeatherControl.vue`: the temperature at the map's centre, with the air quality under it. */
@Composable
fun WeatherControl(state: MapCanvasState, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val store = container.weatherStore
    val weatherState by store.state.collectAsStateWithLifecycle()
    val settings by container.mapStore.settings.collectAsStateWithLifecycle()
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val imperial = units == UnitSystem.Imperial
    var shown by remember { mutableStateOf<WeatherData?>(null) }

    LaunchedEffect(state.cameraIdles) {
        delay(SETTLE_MS)
        val camera = state.currentCamera() ?: return@LaunchedEffect
        store.update(Coordinates(camera.lat, camera.lng), camera.zoom)
    }

    val weather = weatherState.weather.takeIf { settings.weatherShown && !weatherState.loading }
    // Keeps the last reading on screen while the chip fades out.
    var last by remember { mutableStateOf<WeatherData?>(null) }
    if (weather != null) last = weather
    AnimatedVisibility(weather != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        last?.let { reading -> WeatherChip(reading, imperial) { shown = reading } }
    }
    shown?.let { WeatherDetailsSheet(it, imperial) { shown = null } }
}

@Composable
private fun WeatherChip(weather: WeatherData, imperial: Boolean, onClick: () -> Unit) {
    val t = rememberTranslate()
    val label = buildString {
        append("${weather.conditionDescription}, ${displayTemperature(weather.temperature, imperial) ?: "–"}${if (imperial) "°F" else "°C"}")
        weather.airQuality?.let { append(" • ${t("weather.airQuality", emptyMap())}: ${t(aqiLevelKey(it.severity), emptyMap())}") }
    }
    HoverTooltip(label, below = true) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(MapControlMetrics.size / 2),
            color = MaterialTheme.colorScheme.floatingContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            shadowElevation = MapControlMetrics.elevation,
            modifier = Modifier.defaultMinSize(minWidth = MapControlMetrics.size, minHeight = MapControlMetrics.size).semantics { contentDescription = label },
        ) {
            Column(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(painterResource(weatherGlyph(weather).icon), contentDescription = null, modifier = Modifier.size(20.dp))
                    Text(degrees(weather.temperature, imperial), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                }
                weather.airQuality?.let { quality ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            t(aqiLevelKey(quality.severity), emptyMap()),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        AqiDot(quality.severity, 6)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AqiDot(severity: Int, sizeDp: Int) {
    Box(Modifier.size(sizeDp.dp).background(aqiColor(severity), CircleShape))
}

internal fun weatherGlyph(weather: WeatherData) = WeatherGlyph.of(weather.condition, weather.conditionDescription, weather.conditionIcon)

/** The severity scale, green to maroon: a data scale like a transit line's colour, so it ignores the theme. */
internal fun aqiColor(severity: Int): Color = when (aqiSeverity(severity)) {
    1 -> Color(0xFF34C759)
    2 -> Color(0xFFFFCC00)
    3 -> Color(0xFFFF9500)
    4 -> Color(0xFFFF3B30)
    5 -> Color(0xFFAF52DE)
    else -> Color(0xFF7D0D23)
}

@get:DrawableRes
internal val WeatherGlyph.icon: Int
    get() = when (this) {
        WeatherGlyph.Sun -> R.drawable.ic_sunny
        WeatherGlyph.Moon -> R.drawable.ic_clear_night
        WeatherGlyph.Cloud -> R.drawable.ic_cloud
        WeatherGlyph.CloudSun -> R.drawable.ic_partly_cloudy_day
        WeatherGlyph.CloudMoon -> R.drawable.ic_partly_cloudy_night
        WeatherGlyph.Rain -> R.drawable.ic_rainy
        WeatherGlyph.SunRain -> R.drawable.ic_rainy_light
        WeatherGlyph.HeavyRain -> R.drawable.ic_rainy_heavy
        WeatherGlyph.Drizzle -> R.drawable.ic_rainy_light
        WeatherGlyph.Sleet -> R.drawable.ic_weather_mix
        WeatherGlyph.Snow -> R.drawable.ic_weather_snowy
        WeatherGlyph.Snowflake -> R.drawable.ic_ac_unit
        WeatherGlyph.Fog -> R.drawable.ic_foggy
        WeatherGlyph.Wind -> R.drawable.ic_air
        WeatherGlyph.Thunderstorm -> R.drawable.ic_thunderstorm
    }
