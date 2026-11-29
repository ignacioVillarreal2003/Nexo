# syntax=docker/dockerfile:1
FROM node:24-alpine AS build
WORKDIR /workspace

COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund

COPY . .
RUN npx ng build --configuration production

# Sirve la aplicación y hace de proxy hacia las APIs (la configuración la monta el compose de producción).
FROM caddy:2.8-alpine
COPY --from=build /workspace/dist/app/browser /srv
