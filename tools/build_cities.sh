#!/usr/bin/env bash
# Прави по един пакет за градския транспорт на всеки град от tools/city_feeds.json в OUT_DIR.
# Град, чийто фийд не се сваля или не се превръща, се пропуска (с предупреждение).
set -uo pipefail
OUT_DIR="${1:-data-build}"
mkdir -p "$OUT_DIR"
WORK="$(mktemp -d)"
python3 -c "import json;d=json.load(open('tools/city_feeds.json'));[print(k,v) for k,v in d.items() if not k.startswith('_')]" |
while read -r id url; do
  if curl -fsSL --retry 2 --max-time 180 -o "$WORK/$id.zip" "$url" \
     && python3 tools/gtfs2pack.py "$WORK/$id.zip" "$OUT_DIR/bebus-city-$id.json.gz" --feed "$id" --source "$url" --license CC-BY-4.0 --days 3; then
    echo "$id: $(du -k "$OUT_DIR/bebus-city-$id.json.gz" | cut -f1) KB"
  else
    echo "::warning::Градът $id е пропуснат ($url)."
    rm -f "$OUT_DIR/bebus-city-$id.json.gz"
  fi
done
