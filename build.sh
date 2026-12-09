#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
cat head.html body.html app1.js app2.js > index.html
echo "built index.html ($(wc -c < index.html) bytes)"
