# One Dockerfile for all micro frontends: docker build --build-arg APP=map .
FROM node:24-alpine AS build
ARG APP
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npx ng build ${APP}

FROM nginx:1.28-alpine
ARG APP
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/${APP}/browser /usr/share/nginx/html
