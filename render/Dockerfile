# Built on the fork's runtime image, which carries mbgl.node, Node 22 and Mesa llvmpipe:
#   (maplibre-native) scripts/parchment/build-node-linux.sh --arch amd64 --runtime
ARG ARCH=amd64
FROM parchment-render-base:${ARCH}

ENV NODE_ENV=production \
    LP_NUM_THREADS=0 \
    MESA_SHADER_CACHE_DIR=/tmp/mesa-shaders \
    CACHE_DIR=/cache
WORKDIR /render
COPY package.json ./
# npm prunes packages package.json doesn't list, so the base image's mbgl module waits outside node_modules.
RUN mv node_modules/@maplibre /tmp/maplibre \
    && npm install --omit=dev --no-audit --no-fund && npm cache clean --force \
    && mv /tmp/maplibre node_modules/@maplibre \
    && node -e "require('@maplibre/maplibre-gl-native'); require('sharp')" \
    && useradd --system --uid 10002 --home-dir /render render \
    && mkdir -p /cache && chown render /cache
COPY src/ ./src/
USER render
EXPOSE 5002
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s CMD curl -fsS http://localhost:5002/health || exit 1
CMD ["node", "src/server.ts"]
