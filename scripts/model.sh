#!/usr/bin/env bash
set -euo pipefail
dir=app/src/main/assets
mkdir -p "$dir"
file="$dir/migan.onnx"
sha=6f1f3530a1a2324b19752018ce756088b07973cda8d7d890034ace5c8a48c40b
if ! echo "$sha  $file" | sha256sum --check --status; then
  for repo in edgetools/migan andraniksargsyan/migan; do
    if curl --fail --silent --show-error --location --retry 2 --max-time 120 "https://huggingface.co/$repo/resolve/main/migan_pipeline_v2.onnx" -o "$file.tmp" &&
        echo "$sha  $file.tmp" | sha256sum -c -; then
      mv "$file.tmp" "$file"
      break
    fi
  done
fi
echo "$sha  $file" | sha256sum -c -
curl --fail --silent --show-error --location --retry 3 https://huggingface.co/edgetools/migan/raw/main/LICENSE -o "$dir/MI-GAN-LICENSE.txt"
grep -qi 'permission is hereby granted' "$dir/MI-GAN-LICENSE.txt"
