#!/usr/bin/env bash
# Prints a one-hour HS256 JWT for local testing:
#   scripts/dev-token.sh <user-id> [role...]      e.g. scripts/dev-token.sh nora lottery-admin
# Uses the same secret as the application (LOTTERY_JWT_SECRET, or the compose default).
set -euo pipefail

user="${1:?usage: dev-token.sh <user-id> [role...]}"
shift
secret="${LOTTERY_JWT_SECRET:-local-development-secret-change-me!}"

roles=""
for role in "$@"; do
  roles+="${roles:+,}\"$role\""
done

b64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }

header=$(printf '{"alg":"HS256","typ":"JWT"}' | b64url)
payload=$(printf '{"sub":"%s","exp":%d,"roles":[%s]}' "$user" "$(( $(date +%s) + 3600 ))" "$roles" | b64url)
signature=$(printf '%s.%s' "$header" "$payload" | openssl dgst -sha256 -hmac "$secret" -binary | b64url)

echo "$header.$payload.$signature"
