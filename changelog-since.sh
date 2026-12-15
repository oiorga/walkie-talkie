#!/usr/bin/env bash

set -euo pipefail

usage() {
    printf 'Usage: %s YYYY-MM-DD\n' "$(basename "$0")" >&2
}

if [[ $# -ne 1 ]]; then
    usage
    exit 2
fi

start_date=$1

if [[ ! $start_date =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]]; then
    printf 'Error: start date must use YYYY-MM-DD format: %s\n' "$start_date" >&2
    exit 2
fi

if ! date -d "$start_date" '+%F' >/dev/null 2>&1; then
    printf 'Error: invalid start date: %s\n' "$start_date" >&2
    exit 2
fi

repo_root=$(git rev-parse --show-toplevel)
cd "$repo_root"

printf '## %s - Updates since this date\n\n' "$start_date"
printf '# Commits\n\n'

git log \
    --since="${start_date} 00:00:00" \
    --date=short \
    --pretty=format:'- %h - %s'

printf '\n'
