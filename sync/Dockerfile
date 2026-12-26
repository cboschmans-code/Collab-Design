# Build from the repository root: docker build -f sync/Dockerfile .
FROM node:24.24.0-trixie-slim AS build
RUN npm install --global pnpm@12.30.1
WORKDIR /repo
COPY . .
RUN pnpm install --frozen-lockfile --filter @collab/sync... \
  && pnpm --filter @collab/sync... build \
  && pnpm --filter @collab/sync deploy --prod --legacy /out

FROM node:24.24.0-trixie-slim
ENV NODE_ENV=production
WORKDIR /app
COPY --from=build /out .
USER node
EXPOSE 8080
# The pod may use 2 GiB, and stops taking new documents at 1.5 GiB of heap. Node would stop earlier.
CMD ["node", "--max-old-space-size=1700", "dist/main.js"]
