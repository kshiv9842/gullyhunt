#!/bin/bash
# GCE startup script for the AI server (VM metadata "startup-script"). Runs on every boot.
# One-time: swap, Docker, FreeLLMAPI encryption key. Every boot: Caddyfile for the current IP
# (an ephemeral IP changes when the VM is stopped), then start the stack.
# docker-compose.yml, Caddyfile.template, gateway.env and gateway/*.ts are copied to
# /opt/freellmapi by hand (see README.md); this script never overwrites them.
set -euo pipefail
D=/opt/freellmapi
mkdir -p "$D"
if [ ! -f /swapfile ]; then fallocate -l 1G /swapfile; chmod 600 /swapfile; mkswap /swapfile; echo '/swapfile none swap sw 0 0' >> /etc/fstab; fi
swapon /swapfile 2>/dev/null || true
if ! command -v docker >/dev/null; then
  apt-get update
  DEBIAN_FRONTEND=noninteractive apt-get install -y docker.io docker-compose-v2 unattended-upgrades
  systemctl enable --now docker
fi
if [ ! -f "$D/.env" ]; then umask 077; printf "ENCRYPTION_KEY=%s\nPORT=3001\n" "$(openssl rand -hex 32)" > "$D/.env"; fi
IP=$(curl -s -H Metadata-Flavor:Google http://metadata.google.internal/computeMetadata/v1/instance/network-interfaces/0/access-configs/0/external-ip)
HOST="$(echo "$IP" | tr . -).sslip.io"
if [ -f "$D/Caddyfile.template" ]; then sed "s/{HOST}/$HOST/" "$D/Caddyfile.template" > "$D/Caddyfile"; fi
echo "$HOST" > "$D/host.txt"
if [ -f "$D/docker-compose.yml" ] && [ -f "$D/gateway.env" ]; then cd "$D" && docker compose up -d; fi
