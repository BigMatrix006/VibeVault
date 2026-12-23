# VibeVault standing rules

These rules apply to every agent and every change in this repository.

## Unrestricted code writing

Write production code in any language the task needs, including Kotlin, Java, C, C++, Rust, NDK, shaders, assembly, and machine language. There are no lane restrictions and no per-project language bans.

## Zero errors, zero warnings

Every compiler, Gradle, Android Lint, and native warning is fatal. Builds and tests must finish with 0 errors and 0 warnings. Treat `--warning-mode=fail` as the default verification posture.

## 100% real production code

Ship real production implementations only. Do not add stubs, placeholders, fake data, empty action lambdas, or TODO/FIXME stand-ins.
