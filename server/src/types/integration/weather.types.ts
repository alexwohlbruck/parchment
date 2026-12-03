export interface WeatherData {
  locationName?: string // City or location name
  temperature: number // in Celsius
  temperatureFeelsLike: number // in Celsius
  temperatureMin?: number // in Celsius
  temperatureMax?: number // in Celsius
  humidity?: number // percentage
  pressure?: number // hPa
  windSpeed?: number // m/s
  windDirection?: number // degrees
  cloudiness?: number // percentage
  visibility?: number // meters
  condition: string // e.g., "Clear", "Clouds", "Rain", etc.
  conditionDescription: string // e.g., "clear sky", "light rain"
  conditionIcon: string // weather icon code
  airQuality?: AirQuality // Air quality computed with the location's regional standard
  aqiComponents?: {
    co?: number // Carbon monoxide (μg/m³)
    no?: number // Nitrogen monoxide (μg/m³)
    no2?: number // Nitrogen dioxide (μg/m³)
    o3?: number // Ozone (μg/m³)
    so2?: number // Sulphur dioxide (μg/m³)
    pm2_5?: number // Fine particulate matter (μg/m³)
    pm10?: number // Coarse particulate matter (μg/m³)
    nh3?: number // Ammonia (μg/m³)
  }
  timestamp: string // ISO 8601 timestamp
  sunrise?: string // ISO 8601 timestamp
  sunset?: string // ISO 8601 timestamp
}

/** Regional air-quality standards supported by the AQI engine. */
export type AqiStandard =
  | 'us_epa' // United States EPA AQI (0–500), updated May 2024
  | 'eu_eea' // European Environment Agency European Air Quality Index (1–6 bands)
  | 'uk_daqi' // UK Daily Air Quality Index (1–10)
  | 'in_naqi' // India National Air Quality Index (0–500)
  | 'cn_mee' // China MEE / GB 3095-2012 AQI (0–500)
  | 'ca_aqhi' // Canada Air Quality Health Index (1–10+)

/** Pollutants that can drive a regional index. */
export type AqiPollutant = 'pm2_5' | 'pm10' | 'o3' | 'no2' | 'so2' | 'co'

export interface AirQuality {
  standard: AqiStandard // Which regional standard was applied (chosen from the location's country)
  index: number // The standard's own index value (US/CN/IN: 0–500, UK/CA: 1–10+, EU: 1–6 band)
  severity: number // Normalized 1–6 severity; drives the color scale and the friendly word
  dominant: AqiPollutant // The pollutant with the highest sub-index
  source?: 'openaq' | 'model' // Ground sensor (OpenAQ) vs modeled (OpenWeatherMap/CAMS)
  stationName?: string // Name of the OpenAQ station, when source === 'openaq'
}

/** The next few hours at a place, as far as road conditions go. */
export interface WeatherOutlook {
  rain: boolean
  /** Celsius. */
  minTemperature: number
}

export interface WeatherCapability {
  getWeather(lat: number, lng: number, lang?: string): Promise<WeatherData>
  getOutlook?(lat: number, lng: number): Promise<WeatherOutlook>
}
