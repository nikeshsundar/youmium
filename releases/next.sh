#!/bin/bash
# The version to put out, as "version build-number"; nothing when there is none.
# next.sh <today, as 2026-01-31> <versions already out>, with $RELEASE_PLAN: "version date build-number | text" a line
set -euo pipefail
today=$1; out=" ${2//$'\n'/ } "; last=0; n=0
while IFS= read -r line || [[ -n "$line" ]]; do
    n=$((n + 1))
    read -r version date code rest <<< "${line%%|*}" || true
    [[ -z "${version:-}" || $version == \#* ]] && continue
    [[ $version =~ ^[0-9]+(\.[0-9]+)+$ && ${date:-} =~ ^20[0-9]{2}-[0-9]{2}-[0-9]{2}$ && ${code:-} =~ ^[0-9]+$ && -z "${rest:-}" ]] ||
        { echo "RELEASE_PLAN: line $n isn't right" >&2; exit 1; }
    ((code > last)) || { echo "RELEASE_PLAN: the build number in line $n must be above the one before" >&2; exit 1; }
    last=$code
    [[ $out == *" $version "* ]] && continue
    # in order: a later version never comes out before this one
    [[ ! $date > $today ]] && echo "$version $code"
    exit 0
done < <(tr -d '\r' <<< "${RELEASE_PLAN:-}")
