# Build from the repository root: docker build -f canvas-render/Dockerfile .
FROM node:24.24.0-trixie-slim AS build
RUN npm install --global pnpm@12.30.1
WORKDIR /repo
COPY . .
RUN pnpm install --frozen-lockfile --filter @collab/canvas-render... \
  && pnpm --filter @collab/canvas-render... build \
  && pnpm --filter @collab/canvas-render deploy --prod --legacy /out \
  && cp -r web/build/render /out/page

FROM node:24.24.0-trixie-slim
ENV NODE_ENV=production PLAYWRIGHT_BROWSERS_PATH=/browsers
WORKDIR /app
COPY --from=build /out .
# Chromium without a window, what it needs, and fonts. Its version belongs to that of
# playwright-core. The image of Playwright itself has three browsers, and is a few times larger.
COPY canvas-render/fonts.conf /etc/fonts/conf.d/00-collab.conf
RUN node node_modules/playwright-core/cli.js install --with-deps --only-shell chromium \
  && apt-get install -y --no-install-recommends fonts-noto-core fonts-noto-mono \
  && rm -rf /var/lib/apt/lists/*
# A number, because Kubernetes has to see that it is not root.
USER 1000
EXPOSE 8080
CMD ["node", "dist/main.js"]
