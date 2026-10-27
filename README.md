# FAWE Fabric — base scaffold

This is the **base platform** for the independent FAWE Fabric port. It currently contains:

- ReplayMod Preprocessor multi-version layout: `26.1.2`, `26.2`, `26.3`
- Fabric Loom 1.17.20 + Java 25
- `fawe` mod entrypoint (`FaweFabric` wrapper)
- Fabric API dependency
- **FAWE core 2.16.1** dependency
- Fabric platform layer derived from FabricAsyncWorldEdit (GPLv3):
  `FabricWorldEdit`, `FabricWorld`, `FabricPlayer`, `FabricPlatform`,
  `FabricAdapter`, `FabricRegistries`, `FabricConfiguration`, queue/task handlers
- `FabricWorld.get()` returns a real `FabricChunkGet` backed by `LevelChunk`
- `FabricChunkGet` stages blocks in `CharSetBlocks` and writes back on `call()`
- `FAST_PLACEMENT` is still disabled; lighting/heightmaps are best-effort

`FaweFabric` calls `FabricWorldEdit.onInitialize()` inside a `try/catch` so the
current non-fat jar still loads when FAWE core is absent. The production jar
must eventually bundle/shade FAWE core.

26.3-specific tree/structure/entity code paths are currently stubbed to keep the
platform layer compiling; they are not functional yet.

## Versions

| Node | Loader | Fabric API |
|---|---|---|
| 26.1.2 | 0.19.3 | 0.145.4+26.1.2 |
| 26.2 | 0.19.3 | 0.152.1+26.2 |
| 26.3 | 0.19.5 | 0.160.6+26.3 |

Java 25 toolchain is required; Gradle itself can run on Java 21.

## Build（Gradle wrapper 9.5.1）

项目已内置 Gradle 9.5.1 wrapper（`gradle/wrapper/gradle-wrapper.properties` → 阿里云镜像，
命中本机 `~/.gradle/wrapper/dists/gradle-9.5.1-bin` 缓存，零下载）。运行前先设环境：

```powershell
$env:JAVA_HOME = "$env:USERPROFILE\.jdks\ms-21.0.8"        # Gradle 本体跑在 21
$env:GRADLE_USER_HOME = "E:\college\May be games\minecraft\mods\CampusRSTTest\.gradle-home"  # 离线依赖缓存

.\gradlew.bat :26.1.2:build --console=plain   # 编译工具链为 Java 25（common.gradle）
.\gradlew.bat buildAndGather                   # 全节点构建并汇聚 jar 到根 build/libs
```

注意：Gradle 用 21 运行即可；Java 25 是 toolchain 编译要求（本机需装有 JDK 25，toolchain 自动探测）。

## What is intentionally missing

- fast placement (`FAST_PLACEMENT` still false)
- database history
- region restrictions
- functional tree/structure/entity generation on 26.3
- CUI protocol / Lucko permissions (temporarily removed from the platform)
- Arceon
- Axiom

Do not add Arceon or Axiom to this module; those are separate artifacts.

## Layout

```text
gradlew / gradlew.bat      # Gradle 9.5.1 wrapper
gradle/wrapper/            # wrapper jar + properties（阿里云镜像 URL）
build.gradle               # Replay preprocess nodes
settings.gradle            # version subprojects
common.gradle              # Loom/Java/Fabric API
versions/mainProject       # 26.1.2
versions/26.1.2/...
versions/26.2/...
versions/26.3/...
src/main/java/...          # minimal entrypoint
src/main/resources/...     # fabric.mod.json / mixins
```
