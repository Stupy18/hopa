# One Dockerfile for all micro frontends: docker build --build-arg APP=map .
FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
# Before ARG, so all micro frontends share this step and the libraries are downloaded only once.
RUN --mount=type=cache,target=/root/.npm \
    npm ci --no-audit --no-fund --fetch-retries=5 --fetch-retry-mintimeout=5000 --fetch-timeout=120000
ARG APP
COPY . .
RUN npx ng build ${APP}

FROM nginx:1.28-alpine
ARG APP
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/${APP}/browser /usr/share/nginx/html
