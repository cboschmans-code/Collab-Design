# Build from the repository root: docker build -f web/Dockerfile .
FROM node:24.24.0-trixie-slim AS build
RUN npm install --global pnpm@12.30.1
WORKDIR /repo
COPY . .
# The git SHA, so that a report of an error says which code it is about.
ARG RELEASE=dev
RUN pnpm install --frozen-lockfile --filter @collab/web... \
  && RELEASE=$RELEASE pnpm --filter @collab/web... build

FROM nginx/nginx-unprivileged:1.30.9
COPY web/nginx.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /repo/web/dist /usr/share/nginx/html
# Extra origins for the Content Security Policy: object storage and the OpenTelemetry endpoint.
ENV CSP_STORAGE_ORIGIN="" CSP_OTEL_ORIGIN=""
EXPOSE 8080
