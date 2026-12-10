#!/usr/bin/env bash
# Сваля GTFS на БДЖ и прави офлайн пакета за приложението.
# Ако фийдът не е достъпен, взима последния готов пакет от изданието „data“ в GitHub.
#   OUT        - къде да се запише пакетът (по подразбиране app/src/main/assets/bebus-data.json.gz)
#   BDZ_GTFS_URL - адрес на фийда (променлива в GitHub: Settings > Variables > Actions)
#   BDZ_LICENSE  - лиценз за показване в приложението
set -euo pipefail
OUT="${OUT:-app/src/main/assets/bebus-data.json.gz}"
URL="${BDZ_GTFS_URL:-https://gtfs.livetransport.eu/gtfs/bdz.zip}"
LICENSE="${BDZ_LICENSE:-CC-BY-4.0}"
DATA_URL="https://github.com/buildenthusiast/bebus/releases/download/data/bebus-data.json.gz"
WORK="$(mktemp -d)"
mkdir -p "$(dirname "$OUT")"

if curl -fsSL --retry 3 --max-time 120 -o "$WORK/bdz.zip" "$URL" \
   && python3 tools/gtfs2pack.py "$WORK/bdz.zip" "$OUT" --feed bdz --source "$URL" --license "$LICENSE"; then
  echo "Пакетът е направен от $URL"
elif curl -fsSL --retry 3 -o "$OUT" "$DATA_URL"; then
  echo "::warning::Фийдът $URL не е достъпен, ползвам последния пакет от изданието data."
else
  echo "::warning::Няма данни: нито фийдът, нито изданието data са достъпни. Приложението ще ги свали при първо пускане."
  rm -f "$OUT"
fi
