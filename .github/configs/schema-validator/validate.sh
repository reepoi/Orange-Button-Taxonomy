#!/usr/bin/env bash
# Compiles the validator functions and runs the OB OpenAPI validator locally.
#
# Usage: .github/configs/schema-validator/validate.sh [taxonomy.json] [lint-openapi options...]
#
#   taxonomy.json  The taxonomy to validate. Default: Master-OB-OpenAPI.json
#   options        Passed to lint-openapi, e.g. --json or --errors-only
#
# Installs the validator's npm packages into node_modules at the repository root
# the first time, and again when the versions below change.
set -euo pipefail

# Keep these versions the same as in .github/workflows/schema-validator.yaml
packages=(
  ibm-openapi-validator@1.37.8
  @ibm-cloud/openapi-ruleset@1.33.5
  typo-js@1.3.1
  squint-cljs@0.16.215
)

validator_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo_root="$(cd "$validator_dir/../../.." && pwd)"

taxonomy="$repo_root/Master-OB-OpenAPI.json"
if [[ $# -gt 0 && $1 != -* ]]; then
  taxonomy="$(realpath "$1")"
  shift
fi

if ! command -v npm >/dev/null; then
  echo 'npm is required. Install Node.js 24, the version CI uses.' >&2
  exit 1
fi

# The ruleset reads its dictionaries from paths relative to the repository root
cd "$repo_root"

stamp=node_modules/.ob-validator-packages
if [[ "$(cat "$stamp" 2>/dev/null)" != "${packages[*]}" ]]; then
  echo 'Installing validator packages...' >&2
  npm install --no-save --no-package-lock --no-audit --no-fund "${packages[@]}" >&2
  echo "${packages[*]}" > "$stamp"
fi

echo 'Compiling validator functions...' >&2
rm -rf "$validator_dir/functions"
(cd "$validator_dir" && "$repo_root/node_modules/.bin/squint" compile >/dev/null)

output="$(mktemp)"
trap 'rm -f "$output"' EXIT

status=0
node_modules/.bin/lint-openapi "$taxonomy" -r "$validator_dir/.spectral.yaml" "$@" 2>&1 | tee "$output" || status=$?

# If the ruleset fails to load, lint-openapi uses IBM's default ruleset and exits 0
if grep -q 'Using the default IBM Cloud OpenAPI Ruleset instead' "$output"; then
  echo 'Error: the OB ruleset failed to load, so the OB rules did not run.' >&2
  exit 1
fi
exit "$status"
