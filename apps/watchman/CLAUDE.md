# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working in `apps/watchman/`. See [README.md](README.md) for what exists and how to run it. Paths below are relative to this folder.

## Where it's going

watchman is being rebuilt in steps, tracked in #786 and its sub-issues #787–#793:
- the skeleton;
- the release workflow;
- the first endpoint moved from operator;
- the rest of the data gathering;
- `openapi.json` as the contract with operator;
- authorization;
- operations views and actions.

**Versioning during the move:** watchman and operator both stay on `1.0.x` until both apps are deployed to pollux and working. Every release in that time is a patch bump, even one that changes the API or operator's env. The first deploy is watchman 1.0.0 with operator 1.0.2; the major/minor rules in `docs/releasing.md` apply to every release after it.

`docs/architecture.md` and `docs/contracts.md` describe the end state. When what gets built differs from them, update those docs in the same PR, along with `README.md` (which describes only what exists) and `apps/operator/README.md` when an endpoint moves over.

## Conventions

- **Build:** Gradle Kotlin DSL, run only through the wrapper (`./gradlew`) or the `Justfile`. Java 25 via the toolchain. Spring Boot's BOM manages dependency versions, so declare starters without versions.
- **Checks:** `./gradlew check` must pass. It runs Spotless (google-java-format, ktlint for `*.gradle.kts`), compiles with `-Xlint:all -Werror`, and runs the tests. Run `just fmt` before committing.
- **Tests:** MockMvc tests, through `@SpringBootTest` + `@AutoConfigureMockMvc`. Every endpoint gets a test, including that the things that shouldn't be exposed aren't.
- **Paths:** every endpoint lives under `/api`. Anything that needs no token goes under `/api/public/...`, and nothing else is open, so authorization is a single prefix rule with no exceptions. Health and info are actuator endpoints at `/api/public/health` and `/api/public/info`; `/actuator` serves nothing. Group the other endpoints as `/api/<area>/...`. Don't add a public route that collides with an actuator ID (`health`, `info`).
- **Security:** `auth/SecurityConfig` is the only place access rules live. `/api/public/**` is open, and everything else needs a valid Authentik bearer token plus the required group. That's a single rule, so new endpoints are protected without any per-endpoint annotation. Never add sessions, cookies or a login flow; operator owns the login. Spring Security also serves the standard RFC 9728 metadata at `/.well-known/oauth-protected-resource`. That's the one path outside `/api`, and it can't be turned off, only customized.
- **API changes:** `openapi.json` is the contract with operator. After changing an endpoint or a response record, run `just openapi` and commit the regenerated file; `OpenApiContractTests` fails otherwise. Mark a record component `@Nullable` (JSpecify) only if it can be `null`; everything else is required. operator's CI parses the same file with operator's models, so check its result in the same PR. The compatibility rules are in `docs/contracts.md`.
- **Package:** `com.allanshomelab.watchman`, split by feature as it grows rather than by layer.
- **Config:** read from environment variables through `application.yaml` placeholders, each with a safe default or a startup failure that names the variable. Secrets come from the deployment's sops env file, never from `application.yaml`.
- **Version:** `version` in `build.gradle.kts` is the release version. Bump it in the change that will be released.
