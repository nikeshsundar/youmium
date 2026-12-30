#!/bin/bash
# The text of a release: notes.sh <version>, with $RELEASE_PLAN (see next.sh); " / " in its text starts a new paragraph
set -euo pipefail
while IFS= read -r line || [[ -n "$line" ]]; do
    read -r version _ <<< "${line%%|*}" || true
    [[ "${version:-}" == "$1" && $line == *"|"* ]] || continue
    text=${line#*|}; text=${text# }
    printf '%s\n\n' "${text// \/ /$'\n\n'}"
    break
done < <(tr -d '\r' <<< "${RELEASE_PLAN:-}")
cat <<'END'
**Install:** download the APK below and open it on your phone. It installs over the version you have, and your subscriptions and history stay. It needs Android 7.1 or newer and a 64-bit ARM phone (most phones).

Made from [TubeHaus](https://github.com/biolend83/tubehaus) 3.1.0 by biolend83 and contributors, under GPL-3.0. Not affiliated with YouTube or Google.
END
