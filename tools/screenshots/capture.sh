#!/bin/sh
# Makes the six Landing screenshots (spec 0014): for each slot, headless Chrome shows capture.html?slot=<slot> at the
# small file's size with a device scale of 2, and sips writes the large and the small JPEG into assets/shots/.
# Needs only Google Chrome, python3 and sips. Set CHROME to use another Chrome binary.
#   tools/screenshots/capture.sh                      all six slots
#   tools/screenshots/capture.sh history email        only these slots
#   tools/screenshots/capture.sh --refresh-fixtures   fetch the sample data again with curl (rare; see fixtures/SOURCES.md)
set -eu

HERE=$(cd "$(dirname "$0")" && pwd)
ROOT=$(cd "$HERE/../.." && pwd)
OUT="$ROOT/assets/shots"
FIX="$HERE/fixtures"
CHROME=${CHROME:-"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"}
CURL=${CURL:-/usr/bin/curl}

# --- Fixtures (one-time fetch; a normal capture runs offline apart from Google Fonts and the Chart.js CDN) ---
# Five sample cities: Open-Meteo geocoding id, latitude, longitude (from Open-Meteo geocoding).
CITIES="3143244,59.91273,10.74609 3161732,60.39299,5.32415 2673730,59.32938,18.06871 658225,60.16952,24.93545 2618425,55.67594,12.56553"
FROM=2026-08-02
TO=2026-09-01
PIC_DATE=2026-08-31

refresh() {
  mkdir -p "$FIX/gibs"
  lats=$(for c in $CITIES; do echo "$c" | cut -d, -f2; done | paste -sd, -)
  lons=$(for c in $CITIES; do echo "$c" | cut -d, -f3; done | paste -sd, -)
  base="https://historical-forecast-api.open-meteo.com/v1/forecast?latitude=$lats&longitude=$lons"
  base="$base&hourly=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,precipitation,weather_code"
  base="$base&wind_speed_unit=ms&timezone=auto&start_date=$FROM&end_date=$TO"
  for model in best_match metno_nordic; do
    "$CURL" -fsS "$base&models=$model" -o "$FIX/forecast-$model.json"
  done
  "$CURL" -fsS "https://geocoding-api.open-meteo.com/v1/search?name=Helsinki&count=10&language=en&format=json" -o "$FIX/geocoding-helsinki.json"
  # Satellite pictures: the collector's box, layers and pass date (supabase/functions/collect/logic.ts), for PIC_DATE.
  for c in $CITIES; do
    python3 -I - "$c" "$PIC_DATE" <<'EOF' | while read -r name url; do "$CURL" -fsS "$url" -o "$FIX/gibs/$name"; done
import math, sys
from datetime import datetime, timedelta
cid, lat, lon = sys.argv[1].split(","); lat = float(lat); lon = float(lon); date = sys.argv[2]
r4 = lambda n: round(n * 1e4) / 1e4
half_lat = 150 / 111.32
half_lon = min(half_lat / math.cos(math.radians(lat)), 20)
box = [r4(lat - half_lat), r4(lon - half_lon), r4(lat + half_lat), r4(lon + half_lon)]
layers = {"day": ("VIIRS_NOAA20_CorrectedReflectance_TrueColor", 13.5), "night": ("VIIRS_NOAA20_Brightness_Temp_BandI5_Night", 1.5)}
for slot, (layer, hour) in layers.items():
    t = (datetime.strptime(date, "%Y-%m-%d") + timedelta(hours=hour - lon / 15)).strftime("%Y-%m-%d")
    url = ("https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi?SERVICE=WMS&REQUEST=GetMap&VERSION=1.3.0"
           "&LAYERS=" + layer + ",Coastlines_15m&STYLES=&CRS=EPSG:4326&BBOX=" + ",".join(str(v) for v in box) +
           "&WIDTH=512&HEIGHT=512&FORMAT=image/jpeg&TIME=" + t)
    print(cid + "-" + date + "-" + slot + ".jpg", url)
EOF
  done
  echo "Fixtures saved in $FIX. Update fixtures/SOURCES.md with today's date."
}

if [ "${1:-}" = "--refresh-fixtures" ]; then refresh; exit 0; fi

# --- Capture ---
# slot:width:height:stem:small cap:large cap (width x height is the small file; the PNG comes out at twice that; caps in KB).
ALL="hero:960:512:hero:100:280 cities:640:480:feature-cities:60:160 readings:640:480:feature-readings:60:160 history:640:480:feature-history:60:160 satellite:640:480:feature-satellite:60:160 email:640:480:feature-email:60:160"
WANT=${*:-}

PORT=$(python3 -c 'import socket; s = socket.socket(); s.bind(("127.0.0.1", 0)); print(s.getsockname()[1]); s.close()')
PROFILE=$(mktemp -d "${TMPDIR:-/tmp}/weather-shots.XXXXXX")
python3 -m http.server "$PORT" --bind 127.0.0.1 --directory "$ROOT" >/dev/null 2>&1 &
SERVER=$!
cleanup() { kill "$SERVER" 2>/dev/null || true; rm -rf "$PROFILE"; }
trap cleanup EXIT
trap 'exit 1' INT TERM
python3 - "$PORT" <<'PY'
import socket, sys, time
for _ in range(50):
    try:
        socket.create_connection(("127.0.0.1", int(sys.argv[1])), 0.2).close()
        sys.exit(0)
    except OSError:
        time.sleep(0.1)
sys.exit("Capture server didn't start")
PY

# Writes a JPEG at quality 80, or lower in steps of 5 until it fits the cap; drops every APP segment but JFIF and any
# comment (sips writes small EXIF and Photoshop blocks), so no metadata ships. Usage: jpeg <png> <out> <width> <cap KB>.
jpeg() {
  for q in 80 75 70 65 60 55 50 45 40; do
    sips -s format jpeg -s formatOptions "$q" --resampleWidth "$3" "$1" --out "$2" >/dev/null
    python3 -I - "$2" <<'PY'
import sys
path = sys.argv[1]
b = open(path, "rb").read()
out, i = bytearray(b[:2]), 2
while i < len(b) and b[i] == 0xFF and (0xE0 <= b[i + 1] <= 0xEF or b[i + 1] == 0xFE):
    n = int.from_bytes(b[i + 2:i + 4], "big")
    if b[i + 1] == 0xE0:
        out += b[i:i + 2 + n]
    i += 2 + n
open(path, "wb").write(bytes(out + b[i:]))
PY
    size=$(wc -c < "$2")
    if [ "$size" -le $(($4 * 1024)) ]; then echo "$(basename "$2"): ${3}px wide, $(((size + 1023) / 1024)) KB, quality $q"; return 0; fi
  done
  echo "$(basename "$2") doesn't fit in $4 KB" >&2
  return 1
}

mkdir -p "$OUT"
for spec in $ALL; do
  IFS=: read -r slot w h stem small large <<EOS
$spec
EOS
  if [ -n "$WANT" ] && ! echo " $WANT " | grep -q " $slot "; then continue; fi
  png="$PROFILE/$slot.png"
  # Virtual time lets fonts, pictures and Chart.js finish before the screenshot.
  "$CHROME" --headless=new --disable-gpu --no-first-run --no-default-browser-check --user-data-dir="$PROFILE/chrome" \
    --hide-scrollbars --force-device-scale-factor=2 --window-size="$w,$h" --virtual-time-budget=15000 \
    --screenshot="$png" "http://127.0.0.1:$PORT/tools/screenshots/capture.html?slot=$slot" >/dev/null 2>&1
  W2=$((w * 2)); H2=$((h * 2))
  got=$(sips -g pixelWidth -g pixelHeight "$png" | awk '/pixel/ { printf "%s ", $2 }')
  [ "$got" = "$W2 $H2 " ] || { echo "$slot: screenshot is ${got}px, expected ${W2}x${H2}" >&2; exit 1; }
  jpeg "$png" "$OUT/$stem-$W2.jpg" "$W2" "$large"
  jpeg "$png" "$OUT/$stem-$w.jpg" "$w" "$small"
  rm -f "$png"
done
