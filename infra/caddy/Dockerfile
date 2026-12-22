# T-Solve edge proxy: Caddy with the rate-limit module (platform AC-014.11, decision Q8). Both versions are pinned;
# when one changes, change the image tag in infra/compose.staging.yml too, or the server keeps the image it has.
FROM caddy:2.11.9-builder-alpine AS build
RUN xcaddy build v2.11.9 \
    --with github.com/mholt/caddy-ratelimit@v0.1.1-0.20260612195517-5625512f24f6

FROM caddy:2.11.9-alpine
COPY --from=build /usr/bin/caddy /usr/bin/caddy
