# Web client and reverse proxy of one environment: Nginx serves the built site and passes the API
# calls to MS-01 and MS-06, so the page and the API share one origin (no CORS needed).
FROM node:22-alpine AS build
WORKDIR /build
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# "/" makes the client call the API on its own origin (an empty value would fall back to localhost)
ENV VITE_API_BASE_URL=/
RUN npm run build

FROM nginx:1.28-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /build/dist /usr/share/nginx/html
EXPOSE 80
HEALTHCHECK --interval=15s --timeout=5s --retries=5 \
    CMD wget -q -O /dev/null http://127.0.0.1/health || exit 1
