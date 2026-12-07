# Build context is the repository root (the site imports design/tokens and contracts/openapi.yaml).
FROM node:22-alpine AS build
WORKDIR /repo
COPY contracts contracts
COPY design/tokens design/tokens
COPY web web
WORKDIR /repo/web
RUN npm ci --no-audit --no-fund && npm run build

FROM node:22-alpine
ENV NODE_ENV=production PORT=3000 HOSTNAME=0.0.0.0
WORKDIR /app
COPY --from=build /repo/web/.next/standalone ./
COPY --from=build /repo/web/.next/static ./web/.next/static
COPY --from=build /repo/web/public ./web/public
# Next.js writes resized photos and cached API answers here; it runs as "node", so that user must own it.
RUN mkdir -p web/.next/cache && chown node:node web/.next/cache
USER node
EXPOSE 3000
CMD ["node", "web/server.js"]
