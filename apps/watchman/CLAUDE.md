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

`docs/architecture.md` and `docs/contracts.md` describe the end state. When what gets built differs from them, update those docs in the same PR, along with `README.md` (which describes only what exists) and `apps/operator/README.md` when an endpoint moves over.

## Conventions

- **Build:** Gradle Kotlin DSL, run only through the wrapper (`./gradlew`) or the `Justfile`. Java 25 via the toolchain. Spring Boot's BOM manages dependency versions, so declare starters without versions.
- **Checks:** `./gradlew check` must pass. It runs Spotless (google-java-format, ktlint for `*.gradle.kts`), compiles with `-Xlint:all -Werror`, and runs the tests. Run `just fmt` before committing.
- **Tests:** MockMvc tests, through `@SpringBootTest` + `@AutoConfigureMockMvc`. Every endpoint gets a test, including that the things that shouldn't be exposed aren't.
- **Paths:** every endpoint lives under `/api`. Health and info are actuator endpoints at `/api/health` and `/api/info`; `/actuator` serves nothing. Group feature endpoints as `/api/<area>/...`, and put endpoints that need no token under `/api/public/...`. Don't add a route that collides with an actuator ID (`health`, `info`).
- **Package:** `com.allanshomelab.watchman`, split by feature as it grows rather than by layer.
- **Config:** read from environment variables through `application.yaml` placeholders, each with a safe default or a startup failure that names the variable. Secrets come from the deployment's sops env file, never from `application.yaml`.
- **Version:** `version` in `build.gradle.kts` is the release version. Bump it in the change that will be released.
