# syntax=docker/dockerfile:1
FROM golang:1.27.3-alpine3.24@sha256:fa3d596898d9f126af7c01d14ee7597bab3f39cccf392ef36b69fe77cd681f18 AS gosu-build
RUN apk add --no-cache git
WORKDIR /src/gosu
# Rebuilt from the unmodified official source; this is not the vendor release binary.
RUN git init . \
    && git remote add origin https://github.com/tianon/gosu.git \
    && git fetch --depth=1 origin 29b939aa5bd4dc588af765b8248f6e39150d2565 \
    && git checkout --detach FETCH_HEAD \
    && test "$(git rev-parse HEAD)" = 29b939aa5bd4dc588af765b8248f6e39150d2565 \
    && GOTOOLCHAIN=local go mod download \
    && GOTOOLCHAIN=local go mod verify \
    && CGO_ENABLED=0 GOTOOLCHAIN=local go build -trimpath -ldflags='-w' -o /gosu . \
    && go version -m /gosu \
    && /gosu --version \
    && /gosu nobody id

FROM postgres:17.12-alpine3.24@sha256:f9cf3e1f0066f0eb0c48707d864f0ac5941e9ff454a072077d97a4d278d07d73
RUN apk add --no-cache --upgrade \
    busybox=1.37.0-r32 busybox-binsh=1.37.0-r32 ssl_client=1.37.0-r32 \
    libcrypto3=3.5.10-r0 libssl3=3.5.10-r0 libxml2=2.13.9-r5
COPY --from=gosu-build /gosu /usr/local/bin/gosu
LABEL io.lumora.gosu.source="https://github.com/tianon/gosu/tree/29b939aa5bd4dc588af765b8248f6e39150d2565" \
      io.lumora.gosu.toolchain="go1.27.3" \
      io.lumora.image.variant="postgres-17.12-hardened"
RUN chmod 0755 /usr/local/bin/gosu && gosu --version && gosu postgres id && postgres --version
