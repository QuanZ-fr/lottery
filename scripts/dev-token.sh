#!/usr/bin/env bash
# Prints a one-hour HS256 JWT for local testing: scripts/dev-token.sh <user-id>
# Uses the same secret as the application (LOTTERY_JWT_SECRET, or the compose default).
set -euo pipefail

user="${1:?usage: dev-token.sh <user-id>}"
secret="${LOTTERY_JWT_SECRET:-local-development-secret-change-me!}"

b64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }

header=$(printf '{"alg":"HS256","typ":"JWT"}' | b64url)
payload=$(printf '{"sub":"%s","exp":%d}' "$user" "$(( $(date +%s) + 3600 ))" | b64url)
signature=$(printf '%s.%s' "$header" "$payload" | openssl dgst -sha256 -hmac "$secret" -binary | b64url)

echo "$header.$payload.$signature"
