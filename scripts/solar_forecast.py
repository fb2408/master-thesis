#!/usr/bin/env python3
"""
Solar production forecast using Open-Meteo API.
Returns 3-day ahead 15-minute AC power data points.

Strategy
--------
Open-Meteo `minutely_15` solar variables are only reliable for ~2 days ahead.
Instead we fetch **hourly** GHI / DHI / temperature for 4 forecast days (so we
always have an interpolation end-point for the last hour of day 3) and linearly
interpolate every hour boundary into 4 × 15-min sub-intervals.

Solar geometry (zenith/azimuth) and POA irradiance are recalculated at each
exact 15-min timestamp, so the position is always precise even though the
irradiance envelope comes from the interpolated hourly values.

Requirements: requests (pip install requests)

Usage
-----
python solar_forecast.py \\
    --lat 45.81 --lon 15.97 \\
    --capacity-kw 10.0 --tilt 30 --azimuth 180 \\
    [--efficiency 0.20] [--losses 0.14]
"""

import argparse
import json
import math
import sys
from datetime import datetime, timezone

import requests


# ---------------------------------------------------------------------------
# Solar geometry
# ---------------------------------------------------------------------------

def _solar_position(lat_deg: float, lon_deg: float, dt: datetime) -> tuple[float, float]:
    """
    Return (zenith_deg, azimuth_deg) for the given UTC datetime.
    Azimuth: 0 = N, 90 = E, 180 = S, 270 = W.
    Uses Spencer (1971) declination and equation-of-time formulation.
    """
    lat = math.radians(lat_deg)
    doy = dt.timetuple().tm_yday
    hour_utc = dt.hour + dt.minute / 60.0 + dt.second / 3600.0

    B = 2.0 * math.pi * (doy - 1) / 365.0

    decl = (0.006918
            - 0.399912 * math.cos(B)   + 0.070257 * math.sin(B)
            - 0.006758 * math.cos(2*B) + 0.000907 * math.sin(2*B)
            - 0.002697 * math.cos(3*B) + 0.001480 * math.sin(3*B))

    eot = (0.000075
           + 0.001868 * math.cos(B) - 0.032077 * math.sin(B)
           - 0.014615 * math.cos(2*B) - 0.040890 * math.sin(2*B)) * 229.18

    solar_hour = hour_utc + lon_deg / 15.0 + eot / 60.0
    omega = math.radians((solar_hour - 12.0) * 15.0)

    sin_alt = (math.sin(lat) * math.sin(decl)
               + math.cos(lat) * math.cos(decl) * math.cos(omega))
    altitude = math.asin(max(-1.0, min(1.0, sin_alt)))
    zenith_deg = 90.0 - math.degrees(altitude)

    cos_alt = math.cos(altitude)
    if cos_alt < 1e-6:
        return zenith_deg, 180.0

    cos_az = ((math.sin(decl) * math.cos(lat)
               - math.cos(decl) * math.sin(lat) * math.cos(omega)) / cos_alt)
    az = math.degrees(math.acos(max(-1.0, min(1.0, cos_az))))
    if math.sin(omega) > 0:
        az = 360.0 - az
    az = (az + 180.0) % 360.0  # south-based → north-based

    return zenith_deg, az


# ---------------------------------------------------------------------------
# Irradiance model (isotropic sky)
# ---------------------------------------------------------------------------

def _poa_irradiance(
    ghi: float, dhi: float,
    zenith_deg: float, sun_az_deg: float,
    tilt_deg: float, panel_az_deg: float,
    albedo: float = 0.20,
) -> float:
    """Plane-of-array irradiance (isotropic sky model)."""
    tilt      = math.radians(tilt_deg)
    zenith    = math.radians(zenith_deg)
    sun_az    = math.radians(sun_az_deg)
    panel_az  = math.radians(panel_az_deg)

    cos_aoi = (math.cos(zenith) * math.cos(tilt)
               + math.sin(zenith) * math.sin(tilt) * math.cos(sun_az - panel_az))
    cos_aoi = max(0.0, cos_aoi)

    cos_zenith = math.cos(zenith)
    beam_h     = max(0.0, ghi - dhi)
    poa_beam   = (beam_h * cos_aoi / cos_zenith) if cos_zenith > 0.01 else 0.0
    poa_sky    = dhi * (1.0 + math.cos(tilt)) / 2.0
    poa_ground = ghi * albedo * (1.0 - math.cos(tilt)) / 2.0

    return max(0.0, poa_beam + poa_sky + poa_ground)


# ---------------------------------------------------------------------------
# Open-Meteo fetch  (hourly only — reliable for 4+ days ahead)
# ---------------------------------------------------------------------------

def _fetch_open_meteo(lat: float, lon: float) -> dict:
    """
    Fetch hourly shortwave_radiation, diffuse_radiation and temperature_2m
    for 4 forecast days.  We need 4 days so that the last hour of day 3 has
    an interpolation end-point from day 4 hour 0.
    """
    url = "https://api.open-meteo.com/v1/forecast"
    params = {
        "latitude":      lat,
        "longitude":     lon,
        "hourly":        "shortwave_radiation,diffuse_radiation,temperature_2m",
        "forecast_days": 4,   # extra day ensures we have the day-3 23:00→00:00 boundary
        "timezone":      "UTC",
    }
    resp = requests.get(url, params=params, timeout=30)
    resp.raise_for_status()
    return resp.json()


# ---------------------------------------------------------------------------
# 15-min grid construction via linear interpolation
# ---------------------------------------------------------------------------

def _epoch_ms(iso_str: str) -> int:
    return int(datetime.fromisoformat(iso_str).replace(tzinfo=timezone.utc).timestamp() * 1000)


def _build_15min_grid(
    hourly_times: list[str],
    ghi_h:        list,
    dhi_h:        list,
    temp_h:       list,
    n_days:       int = 3,
) -> list[tuple[int, float, float, float]]:
    """
    Linearly interpolate hourly (GHI, DHI, temperature) arrays to 15-min resolution.

    For each consecutive pair of hourly values [h, h+1] we generate 4 sub-points
    at fractions 0/4, 1/4, 2/4, 3/4 of the hour, giving exactly 4 sub-intervals
    per hour (the point at fraction 0 of hour h+1 will be emitted as the start
    of that next hour's group, so no duplication occurs).

    Returns list of (epoch_ms, ghi, dhi, temp_c) — capped to n_days × 96 = 288 points.
    """
    target_points = n_days * 24 * 4  # 288
    grid: list[tuple[int, float, float, float]] = []

    n_hours = len(hourly_times)

    for h in range(n_hours - 1):
        if len(grid) >= target_points:
            break

        t0_ms = _epoch_ms(hourly_times[h])

        g0 = float(ghi_h[h]  if ghi_h[h]  is not None else 0.0)
        d0 = float(dhi_h[h]  if dhi_h[h]  is not None else 0.0)
        c0 = float(temp_h[h] if temp_h[h] is not None else 25.0)

        g1 = float(ghi_h[h+1]  if ghi_h[h+1]  is not None else 0.0)
        d1 = float(dhi_h[h+1]  if dhi_h[h+1]  is not None else 0.0)
        c1 = float(temp_h[h+1] if temp_h[h+1] is not None else 25.0)

        for k in range(4):
            frac = k / 4.0
            ts   = t0_ms + k * 15 * 60 * 1000
            ghi  = max(0.0, g0 + frac * (g1 - g0))
            dhi  = max(0.0, d0 + frac * (d1 - d0))
            temp = c0 + frac * (c1 - c0)
            grid.append((ts, ghi, dhi, temp))

    # Back-fill to exactly 288 if the hourly array ended too early
    while len(grid) < target_points and grid:
        last_ts, last_g, last_d, last_c = grid[-1]
        grid.append((last_ts + 15 * 60 * 1000, last_g, last_d, last_c))

    return grid[:target_points]


# ---------------------------------------------------------------------------
# Main forecast
# ---------------------------------------------------------------------------

def compute_forecast(
    lat:        float,
    lon:        float,
    capacity_kw: float,
    tilt:       float,
    azimuth:    float,
    efficiency: float = 0.20,
    losses:     float = 0.14,
) -> list[dict]:
    """
    Return 288 data points (3 days × 96 per day) at 15-min UTC resolution.
    Each point: {"ts": <epoch_ms>, "inverterAcPower": <kW>}
    """
    raw    = _fetch_open_meteo(lat, lon)
    hourly = raw["hourly"]

    grid = _build_15min_grid(
        hourly_times = hourly["time"],
        ghi_h        = hourly["shortwave_radiation"],
        dhi_h        = hourly["diffuse_radiation"],
        temp_h       = hourly["temperature_2m"],
        n_days       = 3,
    )

    result: list[dict] = []

    for ts_ms, ghi, dhi, temp_c in grid:
        if ghi <= 0.0:
            result.append({"ts": ts_ms, "inverterAcPower": 0.0})
            continue

        dt = datetime.fromtimestamp(ts_ms / 1000.0, tz=timezone.utc)
        zenith_deg, sun_az_deg = _solar_position(lat, lon, dt)

        if zenith_deg >= 90.0:
            result.append({"ts": ts_ms, "inverterAcPower": 0.0})
            continue

        poa = _poa_irradiance(ghi, dhi, zenith_deg, sun_az_deg, tilt, azimuth)

        # NOCT cell temperature model
        t_cell     = temp_c + (poa / 800.0) * (48.0 - 20.0)
        temp_factor = max(0.5, 1.0 + (-0.0040) * (t_cell - 25.0))

        dc_kw = capacity_kw * (poa / 1000.0) * temp_factor
        ac_kw = max(0.0, min(dc_kw * (1.0 - losses), capacity_kw))

        result.append({"ts": ts_ms, "inverterAcPower": round(ac_kw, 4)})

    return result


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------

def main() -> None:
    parser = argparse.ArgumentParser(
        description="3-day solar AC power forecast — 288 × 15-min points."
    )
    parser.add_argument("--lat",         type=float, required=True)
    parser.add_argument("--lon",         type=float, required=True)
    parser.add_argument("--capacity-kw", type=float, required=True)
    parser.add_argument("--tilt",        type=float, required=True,
                        help="Panel tilt [°], 0 = horizontal")
    parser.add_argument("--azimuth",     type=float, required=True,
                        help="Panel azimuth [°], 0=N 90=E 180=S 270=W")
    parser.add_argument("--efficiency",  type=float, default=0.20)
    parser.add_argument("--losses",      type=float, default=0.14,
                        help="System losses fraction, e.g. 0.14 = 14 %%")
    args = parser.parse_args()

    try:
        forecast = compute_forecast(
            lat=args.lat,
            lon=args.lon,
            capacity_kw=args.capacity_kw,
            tilt=args.tilt,
            azimuth=args.azimuth,
            efficiency=args.efficiency,
            losses=args.losses,
        )
        print(json.dumps(forecast))
    except Exception as exc:
        print(json.dumps({"error": str(exc)}), file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
