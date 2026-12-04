# Screenshot fixtures (spec 0014)

Sample data for `tools/screenshots/capture.html`. Real weather for five Nordic sample cities, none of them the owner's.
Fetched once with `tools/screenshots/capture.sh --refresh-fixtures` (curl). A normal capture reads only these files.

Sample cities, in followed order (from Open-Meteo geocoding): Oslo 3143244, Bergen 3161732, Stockholm 2673730,
Helsinki 658225, Copenhagen 2618425. Window 2026-08-02 to 2026-09-01; the capture's fixed clock is 2026-09-01 14:00
Europe/Oslo.

## Files

| File | Request URL | Licence | Fetched |
|---|---|---|---|
| `forecast-best_match.json` | <https://historical-forecast-api.open-meteo.com/v1/forecast?latitude=59.91273,60.39299,59.32938,60.16952,55.67594&longitude=10.74609,5.32415,18.06871,24.93545,12.56553&hourly=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,precipitation,weather_code&wind_speed_unit=ms&timezone=auto&start_date=2026-08-02&end_date=2026-09-01&models=best_match> | Open-Meteo data, CC BY 4.0 | 2026-12-04 |
| `forecast-metno_nordic.json` | <https://historical-forecast-api.open-meteo.com/v1/forecast?latitude=59.91273,60.39299,59.32938,60.16952,55.67594&longitude=10.74609,5.32415,18.06871,24.93545,12.56553&hourly=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,precipitation,weather_code&wind_speed_unit=ms&timezone=auto&start_date=2026-08-02&end_date=2026-09-01&models=metno_nordic> | MET Norway model data (MET Nordic), CC BY 4.0, via Open-Meteo | 2026-12-04 |
| `geocoding-helsinki.json` | <https://geocoding-api.open-meteo.com/v1/search?name=Helsinki&count=10&language=en&format=json> | Open-Meteo geocoding (GeoNames data), CC BY 4.0 | 2026-12-04 |
| `gibs/3143244-2026-08-31-day.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_CorrectedReflectance_TrueColor,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=58.5653,8.0582,61.2602,13.4339&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-31> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |
| `gibs/3143244-2026-08-31-night.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_Brightness_Temp_BandI5_Night,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=58.5653,8.0582,61.2602,13.4339&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-31> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |
| `gibs/3161732-2026-08-31-day.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_CorrectedReflectance_TrueColor,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=59.0455,2.5968,61.7405,8.0515&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-31> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |
| `gibs/3161732-2026-08-31-night.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_Brightness_Temp_BandI5_Night,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=59.0455,2.5968,61.7405,8.0515&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-31> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |
| `gibs/2673730-2026-08-31-day.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_CorrectedReflectance_TrueColor,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=57.9819,15.4271,60.6768,20.7103&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-31> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |
| `gibs/2673730-2026-08-31-night.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_Brightness_Temp_BandI5_Night,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=57.9819,15.4271,60.6768,20.7103&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-31> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |
| `gibs/658225-2026-08-31-day.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_CorrectedReflectance_TrueColor,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=58.8221,22.2266,61.517,27.6443&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-31> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |
| `gibs/658225-2026-08-31-night.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_Brightness_Temp_BandI5_Night,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=58.8221,22.2266,61.517,27.6443&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-30> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |
| `gibs/2618425-2026-08-31-day.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_CorrectedReflectance_TrueColor,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=54.3285,10.1759,57.0234,14.9552&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-31> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |
| `gibs/2618425-2026-08-31-night.jpg` | <https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0&LAYERS=VIIRS_NOAA20_Brightness_Temp_BandI5_Night,Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=54.3285,10.1759,57.0234,14.9552&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=2026-08-31> | Public domain (NASA GIBS / EOSDIS) | 2026-12-04 |

## How the files become app data (capture.js)

- **Readings:** the 00:00 local hour is the Night (12am) slot and 12:00 the Day (12pm) slot of that local date.
  `best_match` is the Open-Meteo column and `metno_nordic` the MET Norway column. As the collector stores them, MET
  Norway has no feels-like (`apparent_temperature` is dropped) and its condition is a MET symbol code mapped from the
  WMO code (`metSymbol` in capture.js; a code with no counterpart stays empty). Wind is in m/s, as stored.
- **Pictures:** the collector's box (about 300 x 300 km), layers, Coastlines overlay and pass date
  (`supabase/functions/collect/logic.ts`), for 31 Aug, the newest date with pictures at the fixed clock.
- **No gaps:** every 00:00 and 12:00 hour of the window has every value for all five cities in both models, so
  nothing is filled from another model. capture.js stops with an error if a temperature is missing.

## metno_nordic archive start (confirmed 2026-12-04)

Test requests for Oslo on the Historical Forecast API with `models=metno_nordic`: 2022-01-01 and 2022-06-01 return
only nulls; 2023-01-01 onwards returns values. The first hour with a value is **2022-11-14T16:00 UTC**, so the
earliest usable `metno_nordic` date is **2022-11-14** (first full day 2022-11-15). The window above is well inside it.

## Note: best_match and metno_nordic agree here

For these five cities Open-Meteo's `best_match` picks MET Nordic, so both files hold the same values at every
00:00 and 12:00 hour of the window. The two columns in the screenshots therefore show the same numbers, and differ in
feels-like (none for MET Norway) and the condition code. This is what the spec asks for (`models=best_match` for the
Open-Meteo column); another model could be used for that column only by changing the spec.

No fixture contains an email address, a user id or a token.
