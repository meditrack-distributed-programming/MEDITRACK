# Web client and reverse proxy of one environment: Nginx serves the built site and passes the API
# calls to MS-01, MS-02, MS-03, MS-05, MS-06, MS-09 and MS-11, so the page and the API share one origin (no CORS needed).
# The build context is the root of the repository: docker build -f clients/web/Dockerfile .

# Stage 1: keep only the workspaces that meditrack-web needs (its own code and its dependencies)
FROM node:22-alpine AS prune
WORKDIR /repo
ENV TURBO_TELEMETRY_DISABLED=1
RUN npm install --global turbo@2.11.13
COPY . .
RUN turbo prune meditrack-web --docker

# Stage 2: install the dependencies first, so this layer is reused while only the code changes
FROM node:22-alpine AS build
WORKDIR /build
COPY --from=prune /repo/out/json/ .
RUN npm ci
COPY --from=prune /repo/out/full/ .
# "/" makes the client call the API on its own origin (an empty value would fall back to localhost)
ENV VITE_API_BASE_URL=/
# Address of Keycloak as the browser sees it: its sign-in page is opened there, not through Nginx
ARG VITE_KEYCLOAK_URL=http://localhost:8180
ENV VITE_KEYCLOAK_URL=${VITE_KEYCLOAK_URL}
RUN npm run build --workspace=meditrack-web

FROM nginx:1.28-alpine
COPY clients/web/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /build/clients/web/dist /usr/share/nginx/html
EXPOSE 80
HEALTHCHECK --interval=15s --timeout=5s --retries=5 \
    CMD wget -q -O /dev/null http://127.0.0.1/health || exit 1
