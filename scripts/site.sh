#!/usr/bin/env bash
# Runs the website (site/) locally, built like GitHub Pages builds it, with live reload (docs/website.md).
#
#   scripts/site.sh                 # http://inilauncher-site.localhost:4000
#   SITE_PORT=4010 scripts/site.sh  # another port
#
# Needs Docker (e.g. Rancher Desktop). Runs in the foreground; Ctrl+C stops it. The first run downloads Ruby and
# the gems (a few minutes); they're kept in the Docker volume inilauncher-site-gems.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PORT="${SITE_PORT:-4000}"
RELOAD_PORT="${SITE_RELOAD_PORT:-35729}"

command -v docker >/dev/null || { echo "Needs Docker (e.g. Rancher Desktop)." >&2; exit 1; }
docker info >/dev/null 2>&1 || { echo "Docker isn't running. Start Rancher Desktop (or Docker) first." >&2; exit 1; }

TTY=(); [ -t 0 ] && TTY=(-it)   # interactive in a terminal, so Ctrl+C stops it

echo "Site: http://inilauncher-site.localhost:$PORT"
exec docker run --rm ${TTY[@]+"${TTY[@]}"} --name inilauncher-site \
  -p "127.0.0.1:$PORT:4000" -p "127.0.0.1:$RELOAD_PORT:$RELOAD_PORT" \
  -v "$ROOT/site:/srv/site:ro" \
  -v "$ROOT/scripts/site:/srv/gems" \
  -v inilauncher-site-gems:/usr/local/bundle \
  -e BUNDLE_GEMFILE=/srv/gems/Gemfile \
  -w /tmp \
  ruby:3.3 \
  sh -c "bundle install --quiet && bundle exec jekyll serve --source /srv/site --destination /tmp/_site \
    --host 0.0.0.0 --port 4000 --livereload --livereload-port $RELOAD_PORT --force_polling"
