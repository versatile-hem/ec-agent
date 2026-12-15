# Tamqor web app + Caddy (https and reverse proxy). Build context is the repository root.
FROM node:22-alpine AS ui
WORKDIR /ui
COPY sellora-ui/package.json sellora-ui/package-lock.json ./
RUN npm ci
COPY sellora-ui/ ./
RUN npm run build

FROM caddy:2-alpine
COPY --from=ui /ui/dist /srv
COPY deploy/Caddyfile /etc/caddy/Caddyfile
