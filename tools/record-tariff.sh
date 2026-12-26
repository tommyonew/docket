#!/bin/bash
# Fetches the tariff of one commodity code and saves the part that the service needs as tariff/CODE.json.
# It takes one code at a time. The address is a free public service, so do not run this in a loop.
set -euo pipefail

code="${1:-}"
if [[ ! "$code" =~ ^[0-9]{10}$ ]]; then
  echo "Usage: tools/record-tariff.sh CODE, where CODE is a commodity code of 10 digits" >&2
  exit 2
fi

cd "$(dirname "$0")/.."
url="https://www.trade-tariff.service.gov.uk/api/v2/commodities/$code"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

curl --fail --silent --show-error --max-time 60 --output "$work/full.json" "$url"
hash=$(shasum -a 256 "$work/full.json" | cut -d ' ' -f 1)
jq --raw-output --from-file tools/keep.jq --arg code "$code" --arg url "$url" --arg hash "$hash" \
  --arg day "$(date -u +%F)" "$work/full.json" > "$work/kept.json"
jq empty "$work/kept.json"

# Nothing is replaced before the new file is complete.
mkdir -p tariff
mv "$work/kept.json" "tariff/$code.json"

{
  cat <<'TEXT'
# Where the tariff files come from

`make record CODE=…` writes this page and the files next to it. Nobody edits them by hand.

Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/). The source is the [UK Trade Tariff](https://www.trade-tariff.service.gov.uk/).

A file keeps the import measures only, so the hash is the one of the full answer.

| Code | Goods | Address | Fetched on | SHA-256 of the full answer |
| --- | --- | --- | --- | --- |
TEXT
  jq --raw-output '"| \(.code) | \(.description) | <\(.source.url)> | \(.source.fetchedOn) | `\(.source.sha256)` |"' tariff/*.json
} > "$work/SOURCES.md"
mv "$work/SOURCES.md" tariff/SOURCES.md

echo "Saved tariff/$code.json: $(jq --raw-output '"\(.type), \(.measures | length) measures"' "tariff/$code.json")"
