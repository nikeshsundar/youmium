#!/bin/bash
# The version to put out now, as "version build-number"; nothing when none is due.
# next.sh <today, 2027-01-06> <versions already out, one a line or in one line>
set -euo pipefail
today=$1; out=" ${2//$'\n'/ } "; last=0
while read -r version date code rest || [[ -n "${version:-}" ]]; do
    [[ -z "${version:-}" || $version == \#* ]] && continue
    [[ $version =~ ^[0-9]+(\.[0-9]+)+$ && ${date:-} =~ ^20[0-9]{2}-[0-9]{2}-[0-9]{2}$ && ${code:-} =~ ^[0-9]+$ && -z "${rest:-}" ]] ||
        { echo "plan.txt: this line isn't right: $version ${date:-} ${code:-} ${rest:-}" >&2; exit 1; }
    ((code > last)) || { echo "plan.txt: the build number of $version must be above $last" >&2; exit 1; }
    last=$code
    [[ $out == *" $version "* ]] && continue
    # in order: a later version never comes out before this one
    [[ ! $date > $today ]] && echo "$version $code"
    exit 0
done < <(tr -d '\r' < "$(dirname "$0")/plan.txt")
