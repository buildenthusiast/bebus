#!/usr/bin/env bash
# Прави по един пакет за градския транспорт на всеки град от tools/city_feeds.json в OUT_DIR.
# Източниците на града се пробват поред (адрес на ZIP или nap:<израз>); град без нито един
# работещ източник се пропуска с предупреждение, а накрая се печата таблица.
set -uo pipefail
OUT_DIR="${1:-data-build}"
mkdir -p "$OUT_DIR"
WORK="$(mktemp -d)"
LIST="$WORK/list.tsv"
python3 - "$LIST" <<'PY'
import json, sys
d = json.load(open("tools/city_feeds.json", encoding="utf-8"))
with open(sys.argv[1], "w", encoding="utf-8") as f:
    for k, v in d.items():
        if k.startswith("_"):
            continue
        for src in (v if isinstance(v, list) else [v]):
            f.write(f"{k}\t{src}\n")
PY
# Всички nap: източници с една заявка към НТД.
NAP_ARGS=()
while IFS=$'\t' read -r id src; do
  [[ "$src" == nap:* ]] && NAP_ARGS+=("$id=${src#nap:}")
done < "$LIST"
if [ ${#NAP_ARGS[@]} -gt 0 ]; then
  python3 tools/fetch_nap_cities.py "$WORK/nap" "${NAP_ARGS[@]}" || echo "::warning::НТД не отговори за градския транспорт."
fi
SUMMARY="$WORK/summary.txt"
while IFS=$'\t' read -r id src; do
  out="$OUT_DIR/bebus-city-$id.json.gz"
  grep -q "^$id " "$SUMMARY" 2>/dev/null && continue
  if [[ "$src" == nap:* ]]; then
    zip="$WORK/nap/$id.zip"; label="НТД"
    [ -f "$zip" ] || continue
  else
    zip="$WORK/$id.zip"; label="$src"
    curl -fsSL --retry 2 --max-time 180 -o "$zip" "$src" || { rm -f "$zip"; continue; }
  fi
  if python3 tools/gtfs2pack.py "$zip" "$out" --feed "$id" --source "$label" --license CC-BY-4.0 --days 3; then
    echo "$id $(du -k "$out" | cut -f1) KB от $label" >> "$SUMMARY"
  else
    rm -f "$out"
  fi
done < "$LIST"
echo "=== Градски транспорт ==="
cut -f1 "$LIST" | uniq | while read -r id; do
  grep "^$id " "$SUMMARY" 2>/dev/null || { echo "$id: няма данни"; echo "::warning::Градът $id е пропуснат (няма работещ източник)."; }
done
