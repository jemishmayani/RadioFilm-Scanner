#!/usr/bin/env bash
# Builds the Google Play App Bundle (.aab). Kept for old habits: it is ./build.sh --play.
exec "$(dirname "$0")/build.sh" --play "$@"
