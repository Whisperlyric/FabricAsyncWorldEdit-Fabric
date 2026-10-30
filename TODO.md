# 已知待办（按优先级）

1. ✅ **undo/历史 NPE**（已修复，`46a7c6b` 2026-10-27）：根因是历史快照经 `load()` 读回时父类 `CharGetBlocks` 给出全空气数组；现 `FabricChunkGet.load()` 从活区块装载数据。实例日志无历史相关 NPE，建议实测一轮 `//undo` / `//redo`（含 tile 方块回滚）后正式关闭。
2. ✅ **翻译管线**（已接入）：官方 `lang/i18n.zip`（147 语言含简繁中）打包至 jar 根 `lang/`；`AbstractPlatform` 自带的类路径 `WorldEditResourceLoader` 自动发现并加载（零代码），`FabricPlayer.getLocale()` 传递玩家语言。验证点：客户端语言为中文时 `//pos1` 反馈应为中文（键 `worldedit.selection.cuboid.explain.primary-area`，官方 i18n.zip 有简繁翻译）。
3. **光照**：暂不自研 Relighter。方案 = 用户装 ScalableLux（已有 fabric 26.3 devbuild，Starlight 接棒者）；实测大编辑光照收敛速度，不可接受再立项自研（语料：FAWE bukkit NMSRelighter + ScalableLux 源码；需做检测让路逻辑）。
4. **大编辑光照滞后观感**：FAWE 设计特性（按 tick 预算分批），async 模式靠整块重发包呈现；Relighter 立项后一并缓解。
5. **sendFakeChunk**：FAWE 假包类型不可构造，权威重发已走 refreshChunk（ChunkPackets）；如需兼容依赖假包 API 的调用方再补。
6. **生物群系四分坐标**：`getBiomeType` 的 quart y 约定未实测验证， biome 编辑异常时优先查这里。
7. **`//set air`**：哨兵判别已恢复（`__RESERVED__=0` 哨兵 vs `AIR=1` 独立序数），实测确认后关闭。
8. **CUI 光影兼容（Photon 26.1.x 不可见）**：客户端渲染侧问题，服务端无责。方案已定：Carpet-Hfut-Addition 独立规则 + 客户端 mixin（设计文档见
   `Carpet-Hfut-Addition-master/docs/cui-photon-compat-design.md`）。
9. **`//regen` 未移植**：`FabricWorld.doRegen` 显式抛 UnsupportedOperationException（对照 Bukkit 适配器的 Regenerator）。
10. **树木/结构生成空实现**：`generateTree/generateFeature/generateStructure` 返回 false，`//forest` 等不可用。
11. ✅ **权限集成 fabric-api 权限模块**（已实现，`12468d7`）：`FabricApiPermissionsProvider` 走 fabric-permission-api-v1（LuckPerms Fabric 等权限 mod 生效，查不到回落原版 op）；模块缺失时自动回落，三版本零编译耦合。待实测：装权限 mod 授权后命令应放行。
12. ✅ **左键空气工具 mixin**（已实现，`b1cac17`）：`MixinServerGamePacketListenerImpl` 多候选方法名 + `resetLastActionTime` 稳定锚点，免 `//#if` 适配 26.3 改名。待实测：superpickaxe/浮空左键工具。
