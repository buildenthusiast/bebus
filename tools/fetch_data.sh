#!/usr/bin/env bash
# Прави офлайн пакета за приложението. По ред на опитване:
#   1. НТД (sipbg.gov.bg): БДЖ + междуградски автобуси (кои набори: tools/nap_feeds.json).
#      Ключ не е нужен; ако има NAP_API_KEY/NAP_API_SECRET, се пращат;
#   2. само БДЖ от BDZ_GTFS_URL (по подразбиране огледалото gtfs.livetransport.eu);
#   3. последният готов пакет от изданието „data“ (освен ако NO_FALLBACK=1).
#   OUT - къде да се запише пакетът (по подразбиране app/src/main/assets/bebus-data.json.gz)
set -euo pipefail
OUT="${OUT:-app/src/main/assets/bebus-data.json.gz}"
URL="${BDZ_GTFS_URL:-https://gtfs.livetransport.eu/gtfs/bdz.zip}"
LICENSE="${BDZ_LICENSE:-CC-BY-4.0}"
DATA_URL="https://github.com/buildenthusiast/bebus/releases/download/data/bebus-data.json.gz"
WORK="$(mktemp -d)"
mkdir -p "$(dirname "$OUT")"

if [ "${SKIP_NAP:-0}" != "1" ] \
   && python3 tools/fetch_nap.py "$WORK/nap" \
   && python3 tools/gtfs2pack.py "$OUT" --feeds-tsv "$WORK/nap/feeds.tsv" --license "$LICENSE"; then
  echo "Пакетът е направен от НТД ($(wc -l < "$WORK/nap/feeds.tsv") фийда)."
  exit 0
fi
[ "${SKIP_NAP:-0}" != "1" ] && echo "::warning::НТД не върна данни, минавам на огледалото на БДЖ."

if curl -fsSL --retry 3 --max-time 120 -o "$WORK/bdz.zip" "$URL" \
   && python3 tools/gtfs2pack.py "$WORK/bdz.zip" "$OUT" --feed bdz --source "$URL" --license "$LICENSE"; then
  echo "Пакетът е направен от $URL"
elif [ "${NO_FALLBACK:-0}" = "1" ]; then
  echo "::error::Няма откъде да се свали разписанието."
  exit 1
elif curl -fsSL --retry 3 -o "$OUT" "$DATA_URL"; then
  echo "::warning::Фийдът $URL не е достъпен, ползвам последния пакет от изданието data."
else
  echo "::warning::Няма данни. Приложението ще ги свали при първо пускане."
  rm -f "$OUT"
fi
