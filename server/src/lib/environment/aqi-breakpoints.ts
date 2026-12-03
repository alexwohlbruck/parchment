import type { AqiPollutant } from '../../types/integration.types'

const MOLAR_VOLUME = 24.45

const MW = { o3: 48.0, no2: 46.0055, so2: 64.066, co: 28.01 }

const ugToPpb = (ug: number, molecularWeight: number) =>
  (ug * MOLAR_VOLUME) / molecularWeight

export const o3Ppm = (ug: number) => ugToPpb(ug, MW.o3) / 1000

const coPpm = (ug: number) => ugToPpb(ug, MW.co) / 1000

const so2Ppb = (ug: number) => ugToPpb(ug, MW.so2)

export const no2Ppb = (ug: number) => ugToPpb(ug, MW.no2)

// ---------------------------------------------------------------------------
// Piecewise-linear breakpoint scales (US EPA, China, India)
// ---------------------------------------------------------------------------

interface Breakpoint {
  cLow: number
  cHigh: number
  iLow: number
  iHigh: number
  severity: number // normalized 1–6 (drives the color + friendly word)
}

export interface PollutantScale {
  /** Convert the raw µg/m³ value into the unit the breakpoints use. */
  convert?: (ug: number) => number
  table: Breakpoint[]
}

const usRow = (
  cLow: number,
  cHigh: number,
  iLow: number,
  iHigh: number,
  severity: number,
): Breakpoint => ({ cLow, cHigh, iLow, iHigh, severity })

export const US_EPA: Partial<Record<AqiPollutant, PollutantScale>> = {
  // PM2.5 (24h, µg/m³) — updated May 2024 (Good ceiling 12→9)
  pm2_5: {
    table: [
      usRow(0.0, 9.0, 0, 50, 1),
      usRow(9.1, 35.4, 51, 100, 2),
      usRow(35.5, 55.4, 101, 150, 3),
      usRow(55.5, 125.4, 151, 200, 4),
      usRow(125.5, 225.4, 201, 300, 5),
      usRow(225.5, 325.4, 301, 500, 6),
    ],
  },
  // PM10 (24h, µg/m³)
  pm10: {
    table: [
      usRow(0, 54, 0, 50, 1),
      usRow(55, 154, 51, 100, 2),
      usRow(155, 254, 101, 150, 3),
      usRow(255, 354, 151, 200, 4),
      usRow(355, 424, 201, 300, 5),
      usRow(425, 604, 301, 500, 6),
    ],
  },
  // O3 (8h, ppm)
  o3: {
    convert: o3Ppm,
    table: [
      usRow(0.0, 0.054, 0, 50, 1),
      usRow(0.055, 0.07, 51, 100, 2),
      usRow(0.071, 0.085, 101, 150, 3),
      usRow(0.086, 0.105, 151, 200, 4),
      usRow(0.106, 0.2, 201, 300, 5),
      usRow(0.201, 0.604, 301, 500, 6),
    ],
  },
  // CO (8h, ppm)
  co: {
    convert: coPpm,
    table: [
      usRow(0.0, 4.4, 0, 50, 1),
      usRow(4.5, 9.4, 51, 100, 2),
      usRow(9.5, 12.4, 101, 150, 3),
      usRow(12.5, 15.4, 151, 200, 4),
      usRow(15.5, 30.4, 201, 300, 5),
      usRow(30.5, 50.4, 301, 500, 6),
    ],
  },
  // SO2 (1h, ppb; upper bands use the 24h figure per EPA)
  so2: {
    convert: so2Ppb,
    table: [
      usRow(0, 35, 0, 50, 1),
      usRow(36, 75, 51, 100, 2),
      usRow(76, 185, 101, 150, 3),
      usRow(186, 304, 151, 200, 4),
      usRow(305, 604, 201, 300, 5),
      usRow(605, 1004, 301, 500, 6),
    ],
  },
  // NO2 (1h, ppb)
  no2: {
    convert: no2Ppb,
    table: [
      usRow(0, 53, 0, 50, 1),
      usRow(54, 100, 51, 100, 2),
      usRow(101, 360, 101, 150, 3),
      usRow(361, 649, 151, 200, 4),
      usRow(650, 1249, 201, 300, 5),
      usRow(1250, 2049, 301, 500, 6),
    ],
  },
}

// ---------------------------------------------------------------------------
// China MEE / GB 3095-2012 (IAQI 0–500), concentrations in µg/m³ (CO in mg/m³).
// ---------------------------------------------------------------------------

// IAQI breakpoints are shared: 0,50,100,150,200,300,400,500 → severity 1..6
const cnScale = (
  cuts: number[],
  convert?: (ug: number) => number,
): PollutantScale => {
  const iaqi = [0, 50, 100, 150, 200, 300, 400, 500]
  const table: Breakpoint[] = []
  for (let i = 0; i < cuts.length - 1; i++) {
    table.push({
      cLow: cuts[i],
      cHigh: cuts[i + 1],
      iLow: iaqi[i],
      iHigh: iaqi[i + 1],
      severity: Math.min(i + 1, 6),
    })
  }
  return { convert, table }
}

export const CN_MEE: Partial<Record<AqiPollutant, PollutantScale>> = {
  pm2_5: cnScale([0, 35, 75, 115, 150, 250, 350, 500]),
  pm10: cnScale([0, 50, 150, 250, 350, 420, 500, 600]),
  o3: cnScale([0, 160, 200, 300, 400, 800, 1000, 1200]), // 1h
  no2: cnScale([0, 100, 200, 700, 1200, 2340, 3090, 3840]), // 1h
  so2: cnScale([0, 150, 500, 650, 800, 1600, 2100, 2620]), // 1h→24h upper
  co: cnScale([0, 5, 10, 35, 60, 90, 120, 150], (ug) => ug / 1000), // 1h, mg/m³
}

// ---------------------------------------------------------------------------
// India CPCB NAQI (0–500), concentrations in µg/m³ (CO in mg/m³).
// ---------------------------------------------------------------------------

// NAQI index bands: 0-50,51-100,101-200,201-300,301-400,401-500 → severity 1..6
const inScale = (
  cuts: number[],
  convert?: (ug: number) => number,
): PollutantScale => {
  const iaqi = [0, 50, 100, 200, 300, 400, 500]
  const table: Breakpoint[] = []
  for (let i = 0; i < cuts.length - 1; i++) {
    table.push({
      cLow: cuts[i],
      cHigh: cuts[i + 1],
      iLow: iaqi[i],
      iHigh: iaqi[i + 1],
      severity: Math.min(i + 1, 6),
    })
  }
  return { convert, table }
}

export const IN_NAQI: Partial<Record<AqiPollutant, PollutantScale>> = {
  pm2_5: inScale([0, 30, 60, 90, 120, 250, 380]), // 24h
  pm10: inScale([0, 50, 100, 250, 350, 430, 510]), // 24h
  o3: inScale([0, 50, 100, 168, 208, 748, 940]), // 8h
  no2: inScale([0, 40, 80, 180, 280, 400, 520]), // 24h
  so2: inScale([0, 40, 80, 380, 800, 1600, 2000]), // 24h
  co: inScale([0, 1, 2, 10, 17, 34, 50], (ug) => ug / 1000), // 8h, mg/m³
}

// ---------------------------------------------------------------------------
// EU — EEA European Air Quality Index (1–6 bands), µg/m³. Band = max over
// pollutants; no interpolated number. Uses the bands revised July 2025
// (aligned to WHO 2021 + Directive (EU) 2024/2881), 1-hour reference — the
// values the live EEA index now serves.
// ---------------------------------------------------------------------------

// Upper bounds of bands 1–5 (band 6 = anything above band-5 ceiling).
export const EU_BANDS: Partial<Record<AqiPollutant, number[]>> = {
  pm2_5: [5, 15, 50, 90, 140],
  pm10: [15, 45, 120, 195, 270],
  no2: [10, 25, 60, 100, 150],
  o3: [60, 100, 120, 160, 180],
  so2: [20, 40, 125, 190, 275],
}

export const UK_BANDS: Partial<Record<AqiPollutant, number[]>> = {
  // Upper bound of DAQI points 1–9 (point 10 = above the last bound).
  o3: [33, 66, 100, 120, 140, 160, 187, 213, 240], // 8h running mean
  no2: [67, 134, 200, 267, 334, 400, 467, 534, 600], // 1h
  so2: [88, 177, 266, 354, 443, 532, 710, 887, 1064], // 15min
  pm2_5: [11, 23, 35, 41, 47, 53, 58, 64, 70], // 24h
  pm10: [16, 33, 50, 58, 66, 75, 83, 91, 100], // 24h
}
