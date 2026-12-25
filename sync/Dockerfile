# Build from the repository root: docker build -f sync/Dockerfile .
FROM node:24.24.0-trixie-slim AS build
RUN npm install --global pnpm@12.30.1
WORKDIR /repo
COPY . .
RUN pnpm install --frozen-lockfile --filter @collab/sync... \
  && pnpm --filter @collab/sync build \
  && pnpm --filter @collab/sync deploy --prod --legacy /out

FROM node:24.24.0-trixie-slim
ENV NODE_ENV=production
WORKDIR /app
COPY --from=build /out .
USER node
EXPOSE 8080
CMD ["node", "dist/main.js"]
