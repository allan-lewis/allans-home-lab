# operator: build the Leptos frontend (WASM, via trunk) and the Axum server,
# then ship both in a distroless image that runs as non-root.

FROM rust:1-bookworm AS builder

# Prebuilt trunk, checked against the release's published checksum.
ARG TRUNK_VERSION=0.22.3

WORKDIR /app

RUN rustup target add wasm32-unknown-unknown \
  && curl -fsSLO "https://github.com/trunk-rs/trunk/releases/download/v${TRUNK_VERSION}/trunk-x86_64-unknown-linux-gnu.tar.gz" \
  && curl -fsSL "https://github.com/trunk-rs/trunk/releases/download/v${TRUNK_VERSION}/trunk-x86_64-unknown-linux-gnu.tar.gz.sha256" \
     | awk '{print $1 "  trunk-x86_64-unknown-linux-gnu.tar.gz"}' | sha256sum -c - \
  && tar -xzf trunk-x86_64-unknown-linux-gnu.tar.gz -C /usr/local/bin trunk \
  && rm trunk-x86_64-unknown-linux-gnu.tar.gz

COPY Cargo.toml Cargo.lock ./
COPY index.html ./
COPY authentik.png favicon.svg header-icon-light.svg header-icon-dark.svg ./
COPY src ./src

RUN trunk build --release
RUN cargo build --release --locked --bin server


# glibc matches the bookworm builder; includes CA certificates.
FROM gcr.io/distroless/cc-debian12:nonroot AS runtime

WORKDIR /app

COPY --from=builder /app/target/release/server /app/server
COPY --from=builder /app/dist /app/dist

EXPOSE 3000

ENTRYPOINT ["/app/server"]
