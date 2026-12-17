#!/usr/bin/env bash
set -euo pipefail
# The offline mannequin is versioned with the app.
echo '0105430a9f37b320568ee893e185d4d2174c4a084ff4a5d70bb3aeb687a399ca  app/src/main/assets/form.mhb' | sha256sum --check
