# Build a static binary; the runtime image only needs CA certificates (for
# the HTTPS public IP lookup), which distroless/static provides.
FROM golang:1.26-alpine AS build

WORKDIR /src

COPY go.mod go.sum ./
RUN go mod download

COPY . .

# Set by CI from the herald/vX.Y.Z tag; "dev" for local builds.
ARG VERSION=dev
RUN CGO_ENABLED=0 go build -trimpath -ldflags "-s -w -X main.version=${VERSION}" -o /out/herald .

FROM gcr.io/distroless/static-debian12:nonroot

COPY --from=build /out/herald /herald

# Prometheus scrapes this port on every host.
EXPOSE 9102

# Runs as the distroless "nonroot" user. Reading the NixOS generation
# symlinks needs no privileges.
USER nonroot:nonroot

ENTRYPOINT ["/herald"]
