# 已知待办（按优先级）

1. **undo/历史 NPE**：`AbstractChangeSet.processSet` 里 `get` 为 null——get 侧区块缓存供应链（`getOrCreateWorldCache` → `World.get(cx,cz)` → 历史配对）需逐环比对 bukkit 适配器接完。现状：//set 本身不受影响，undo 触发时日志报 NPE。
2. **光照**：暂不自研 Relighter。方案 = 用户装 ScalableLux（已有 fabric 26.3 devbuild，Starlight 接棒者）；实测大编辑光照收敛速度，不可接受再立项自研（语料：FAWE bukkit NMSRelighter + ScalableLux 源码；需做检测让路逻辑）。
3. **大编辑光照滞后观感**：FAWE 设计特性（按 tick 预算分批），async 模式靠整块重发包呈现；Relighter 立项后一并缓解。
4. **sendFakeChunk**：FAWE 假包类型不可构造，权威重发已走 refreshChunk（ChunkPackets）；如需兼容依赖假包 API 的调用方再补。
5. **生物群系四分坐标**：`getBiomeType` 的 quart y 约定未实测验证， biome 编辑异常时优先查这里。
