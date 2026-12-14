# syntax=docker/dockerfile:1
#
# Angular SPA: Node ile derlenir, nginx ile sunulur.
#   docker build -t cuzdan/frontend frontend
#
# nginx iki iş yapar (nginx/default.conf.template):
#   - SPA fallback: /dashboard gibi derin bir adres yenilenince index.html döner, rotayı Angular çözer
#   - /api/** isteklerini gateway'e iletir: tarayıcı için tek köken (origin), CORS ve cookie sorunu yok
#
# Gateway adresi çalışma anında API_UPSTREAM ile verilir (varsayılan compose servis adı api-gateway:8080);
# resmi nginx imajı /etc/nginx/templates altındaki şablonu açılışta envsubst ile doldurur.

# ---------- 1. build ----------
FROM node:22-alpine AS build
WORKDIR /app

# Önce yalnızca bağımlılık tanımları: kod değişse de npm ci katmanı önbellekten gelir
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund

COPY . .
RUN npx ng build --configuration production

# ---------- 2. runtime ----------
FROM nginx:1.27-alpine
ENV API_UPSTREAM=api-gateway:8080
# Şablonda yalnızca bu değişken doldurulsun; nginx'in kendi $uri, $host gibi değişkenlerine dokunulmasın
ENV NGINX_ENVSUBST_FILTER=^API_UPSTREAM$

COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY nginx/security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html

EXPOSE 80
HEALTHCHECK --interval=15s --timeout=3s --retries=3 CMD wget -q --spider http://127.0.0.1/healthz || exit 1
