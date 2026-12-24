# Genesis Lab（创世实验台）— 产品与技术架构设计方案（v2.0 · 红队锁定版）

> **目标赛事**：PICO Space Program 2026（提交截止：`2026-12-19 09:00` CST；`H0 = 2026-12-17 13:00`）  
> **目标赛道**：最佳 / 优秀 PICO Spatial 空间应用（原生 Spatial SDK 专属 7 席）、最佳创意创作者  
> **一句话定位**：在眼前的微缩实验台上，从一滴水、一粒尘土、一束火焰开始，亲手合成万物、演化生命与村落，并最终将整个空间展开为浩瀚星海。  
> **实证基线**：本方案已通过 Codex（`gpt-6.3-astra` / `xhigh`）深度红队评审，并完成 DevBox SDK `6.3.4` 编译探针与 PICO Emulator `6.3.0` 三轮实机布局验证（详见 [RED_TEAM_REVIEW.md](RED_TEAM_REVIEW.md) 与 [review/SDK_PROBE.md](review/SDK_PROBE.md)）。

---

## 1. 竞赛定位与核心体验

### 1.1 突围策略与评分映射（100 分制）
- **核心融合配方**：**30% 实验台物理实体操作 + 40% 万物合成探索 + 30% 微缩世界实时演化**。
- **最核心的 60 秒抓人体验**：开场只引导“点水投入空环成海 → 水+土得泥 → 泥+土得岛 → 岛投入台座瞬间从海面升起”，左侧图鉴、中上演化图谱、右侧手记与提示同步反馈，让评委在首分钟内亲手改变眼前的 3D 世界，并最终在注入 `cosmos` 后一键展开可逆星海与字幕 *"世界最初一无所有，直到你伸出了手。"*

| 评分维度 | 分值 | 核心得分锚点 |
| --- | --- | --- |
| 创新 | 25 | 实体 3D 元素合成 + 显式注入驱动微缩世界 8 阶段演化 + 可逆星海终幕 |
| 功能设计 | 25 | 40 元素 / 60 配方无环可达图、三扇真独立窗口同源联动、可执行分步提示、原子存档与独立演示会话 |
| 界面视觉 | 15 | 统一晶石微缩低多边形风格 + 100% 原生 SpatialUI（`PicoTheme`，零 Material）+ 专属 3D 应用图标 |
| 交互体验 | 15 | 单指针鼠标点击飞合/投放 + 单手拖拽磁吸预览 + 可选双手缩放/真机桌面贴合，双端皆可完整通关 |
| 完成度 | 10 | 候选包连续 30 分钟长稳无崩溃/丢档、全量 JVM 单测覆盖、零阻断异常 |
| 路演表现 | 10 | 一键复位 + 独立内存会话 30 秒引导演示模式（不污染正式存档）+ 清晰开源架构与构建文档 |

### 1.2 已验证的工程环境与分工
- **本机（macOS ARM64）**：代码编辑、`pico-cli 1.0.0`、PICO Emulator `6.3.0`（`Pico_Emulator_6_3` / `emulator-5554`）、Codex CLI（`gpt-6.3-astra` / `xhigh`）。
- **远端编译机（`devbox` / `10.37.38.206`，Debian x86_64）**：OpenJDK 17 + Android SDK 35（`build-tools 35.0.0`、`platforms/android-35`），通过 `scripts/build-devbox.sh` 编译与执行 JVM 单测并拉回 `dist/app-debug.apk`。
- **工程基线**：`com.genesislab.spatial`，PICO Spatial SDK BOM `6.3.4`，AGP `8.13.2`，Kotlin `2.1.20`，`stage` 模板。

---

## 2. Decision Lock（红队实证锁定方案）

### 2.1 容器、多窗口与混合现实方案（已实机验证）
1. **单入口 `DefaultStage`（Full Space）**：
   - 保持 `SpatialApplication` 与 `LaunchActivity`，在 `Main.kt` 的单一 `SpatialAppScope` 内注册 1 个 `DefaultStage` 与 3 个同级 Planar `WindowContainer`，每个容器根部独立包裹 `PicoTheme`。
   - `Stage` 内仅保留**唯一一个 `SpatialView`** 承载 3D 实验台、元素球、微缩世界、星幕与底部精简 `AttachmentPanel` Dock。
   - Manifest 保持 `pico.spatial.stage.style=1`（`StageStyle.Mixed`），将 `pico.spatial.stage.id` 改为 `genesis_lab`，清理无效的 `100/100/100` Progressive 沉浸元数据。
2. **三扇独立协作 Planar `WindowContainer`（已于 `docs/review/layout.png` 实证）**：
   - `graph`（中上，`480.dp × 180.dp`，`tag = "main"`）：演化图谱，展示 1/8–8/8 阶段灯、当前注入目标与最近因果链。由 `HomeStage` 在会话首次进入时调用 `LocalSpatialNavigator.current.openWindowContainer("graph", tag = "main")` 打开（以会话级 `openedOnce` 守卫，绝不在用户手动关窗后擅自重开）。
   - `codex`（左侧，`352.dp × 360.dp`，`Placement.left(hub, 32.dp)`）：元素图鉴，按分类筛选、点击任意已发现元素立即在台面生成新 3D 实例。
   - `log`（右侧，`352.dp × 360.dp`，`Placement.right(hub, 32.dp)`）：合成手记（最近 20 条）、可执行分步提示、世界与演示控制。
   - **降级兜底**：Dock 提供单独恢复任一窗口的按钮；小视口下可折叠 `graph` 为单行或并入 `log`（确保至少 2 扇真正独立的协作窗口）。
3. **“房间化为星空”终幕（`StageStyle.Mixed` + ECS 内视星穹）**：
   - 不依赖未证实的运行时 `immersion` setter、不切换 `StageStyle.Progressive`、不重开 Stage。
   - 采用内视穹顶球体（`UnlitMaterial` + `MaterialCullingMode.FRONT` + `BlendingMode.TRANSPARENT` + `OpacityControllerComponent`）叠加单网格 840 颗双面无光照星点（`stars.glb`），由 ECS `System` 平滑淡入至 `opacity = 0.92`，并同步浮现结尾字幕；支持一键退出星幕（仅清除 `showFinale`，保留永久进度 7）与重复播放。
   - 保底降级：若 `stars.glb` 缺失，保留透视并展示原生几何星环与字幕，绝不压黑界面。
4. **坐姿和站姿定位**
   - `HMDTrackingProvider` 的监听器只保存有效姿态。主线程收到首个有效样本时，按头部位置和水平朝向定位 `genesis_root`。没有有效样本时保持参考眼高 1.65 m、朝向 −Z。实验台中心默认在眼前 1.20 m、眼下 28 cm。
   - Dock 与右窗「控制」的「对齐身前」按最新有效姿态重新定位并清零三轴偏移，保留缩放。「台座复位」同时重置偏移和缩放，保留当前朝向。台沿下方横杆可拖动，右窗高度和远近每步 5 cm。放大时限制最近距离，避免前排球穿过眼平面。

### 2.2 手势输入与单鼠标全通关契约
- **手势分工。** 在同一个 `SpatialView` 上仅为 `detectSpatialPointerEvent` 和 `detectSpatialScaleGesture` 分别注册两个独立的 `.pointerInput`（消除双识别器竞争）。`detectSpatialPointerEvent` 统一处理点选（`1–340 ms` 捏合释放）、`InteractionKind.Poke` 防误触、`Poke ↔ DirectPinch` 双向无缝过渡（在碰撞体内松开拇指与食指切回 `Poke` 时立即释放抓取）、逐批 `seen` 指针核对清理孤儿指针、180 ms 释放冷却，以及元素球、发射座与横杆的右手坐标系 `content.convertPosition` 3D 拖拽；`detectSpatialScaleGesture` 专用于世界核心双手缩放。
- **输入所有权。** 每个指针独立判断拖动距离。直接抓取超过 16 mm、注视或射线捏合超过 18 mm 时开始消费事件。`MultiGrab` 最多持有两个不同的球，与 `DeskMove`、`Scaling`、`Commit` 互斥。取消时清理预览，提交时用唯一 `operationId` 去重。
- **坐标、轮盘与回收星璇。** 像素位移经 `convertPosition` 转为舞台米制并消去根节点偏航。8 槽元素球沿台座外围 `r = 0.395 m, y = 0.118 m` 行星轨道匀速旋转（闲置 `12°/s`、选中 `4°/s`、抓握时平滑刹停），自动常备 `6/8` 槽（保留 2 槽给神谕/图鉴/发射座）并每 10 秒智能轮换未锁定且超出 28 秒新球保护期的空闲元素；右外侧下方 `(0.62, -0.08, 0.18)` 挂载 3D 炼金回收星璇（距轮盘 `31.9 cm`、`r = 10.5 cm` 圆柱口、`0.22 s` 悬停蓄力确认，释放优先级严格为双手合成 → 单手磁吸 → 投入世界 → 回收），杜绝误吞。台座局部高度设硬下限：实心岛盘（`r <= 0.36 m`）上方 `local.y >= 0.042 m`，盘外 `local.y >= -0.06 m`（上限 `0.52 m`、`root.z <= -0.20 m`），并由 `36 cm` 眼部安全球兜底。
- **远程眼追捏合（眼追抓过来）。** `GazePinch` 和 `RayBasedPinch` 支持短捏（`1–180 ms`）点选，追踪手拉动 `>= 1.4 cm` 或稳住按满 `160 ms` 即自动拉近。`HandTrackingProvider`（运行时授权后自动重连启动）严格校验 `isPinching`（双捏合 `>= 0.15` 差值消歧）并中途锁定 `handSide`，且通过 `EYE_LOCAL + rotateInverseYaw(handTrackingPos - headTrackingPos, rootYawRad)` 同源头手差值映射到根空间（兼容地面原点与 `head.y ≈ 0 m` 头部原点，支持宽扶手手区 `z ∈ [-1.05, +0.05]`）；`presentInFrontOfHand` 仅沿水平前向（`-Z`）前推 `15 cm` 并将高度钳位在工作台舒适视线带（`>= deskY - 0.04 m`），到达后按实测手部位移（水平 `1.15×`、垂直 `1:1`）平滑跟随，同时屏蔽拉近期间及超 `14 cm` 射线跳变；无手追数据时在 `0.18 s` 内平稳滑入胸前安全区（`z = -0.52 m`）。
- **必保单指针通路（模拟器与无双手环境 100% 通关）**：
  1. **点选 A → 点选 B** 触发飞向合成（与拖拽释放共用同一 `Combine` 命令）。
  2. **点选 A → 点选微缩世界** 触发注入（与拖拽投放共用同一 `Inject` 命令）。
  3. **Dock 与控制窗。** 可点选基础元素、投入世界、清空台面或对齐身前。右窗「控制」支持台座高度、远近和缩放微调。

---

## 3. 40 元素无序二元配方图与 8 阶段世界演化

### 3.1 数据契约（采用已验证的 `docs/review/recipes.candidate.json`）
- **规模**：40 个元素（4 基础 + 10 自然 + 10 生态 + 8 生命与时间 + 8 文明与星海），全蛇形 ID（如 `elem_water_01` 用于 Entity 命名，严禁连字符）；60 条无序二元配方（36 条主干 `primary` + 24 条高直觉替代 `alternate`）。
- **数学证明**：
  - 仅 36 条主干配方即可从 4 基础元素 100% 到达 40/40 元素；
  - 全部 60 条配方无环、无重复键、无悬空 ID、结果与原料顺序无关（820 个含自配无序对中 60 命中）；
  - **前 12 条主干配方（16 元素）直接构成 H20 完整垂直切片**，可完整走完 0 → 7 全部 8 个世界阶段！
- **实体实例模型**：明确区分 `ElementId`（元素类型，永久可从图鉴或基础座免费复取）与 `InstanceId`（台面实体副本，台面活动上限 8 球），支持 8 组同种元素配对（如 `fire + fire → star`、`star + star → galaxy`、`water + water → ocean`、`plant + plant → forest`、`village + village → city` 等），且拒绝同一 `InstanceId` 与自身合成。
- **Tier 仅作内容分类**：不把 Tier 当作前置解锁门槛，避免跨 Tier 合法配方被人为锁死。

### 3.2 唯一显式演化序列（7 次注入，阶段 0 → 7，UI 展示 `1/8` – `8/8`）

| 阶段 | UI 进度 | 唯一推进注入物 | 微缩世界必须肉眼可见的变化 |
| --- | --- | --- | --- |
| 0 | 1 / 8 | 新档初始 | 发光炼金空环 + 4 基础元素发射座 |
| 1 | 2 / 8 | 注入 `water` | 圆形海洋水面铺开并带微动涟漪 |
| 2 | 3 / 8 | 注入 `island` | 低多边形分层主岛从海面升起 |
| 3 | 4 / 8 | 注入 `rain` | 岛屿上空凝聚云朵并垂落池化雨丝 |
| 4 | 5 / 8 | 注入 `plant` | 岛面覆绿、低多边形树群弹性拔地生长 |
| 5 | 6 / 8 | 注入 `life` | 晶石灵兽沿岛屿路径跳跃巡游（+飞鸟盘旋） |
| 6 | 7 / 8 | 注入 `village` | 暖光木屋村落与灯塔点亮岛屿 |
| 7 | 8 / 8 | 注入 `cosmos` | 内视星幕（`opacity → 0.92`）+ 840 颗星穹展开 + 字幕浮现（可随时退出返回台面） |

> 约束：每次仅接受下一阶段唯一推进注入物（提前投入给出明确提示并保留原球，绝不跳关）；`star`/`galaxy` 解锁台座外环星轨装饰，不抢跑终幕。

### 3.3 独立演示会话（30 秒 Demo 引导）
- 右窗点击「30s 演示」时克隆独立的内存 `GameStore` 会话（**严禁写盘污染正式存档**），按真实命令派发 0→7 全部核心拍点并实时校验状态成功，随时可退出并无缝还原正式世界。

---

## 4. 3D 资产、渲染与音频策略

- **双轨资产管线**：
  - **永久保底层**：共享 `MeshResource`（球/环/盒/锥）+ `UnlitMaterial`/`PhysicallyBasedMaterial` + `ShapeResource` + `PhysicsMaterialResource`，不依赖任何外部文件即可冷启完整可玩。
  - **精选静态 GLB 2.0 英雄模型**（Python 脚本生成，存于 `app/src/main/assets/models/`）：台座环、海岛地形、森林树群、晶石小动物、暖光村落与灯塔、晶石核、单网格 840 颗星穹（`stars.glb`）。严格遵守：米制、右手系 +Y 向上/-Z 朝前、内嵌 4 字节对齐 buffer、`POSITION` 含 min/max、归一法线、线性顶点色 `COLOR_0` + 白色 `baseColorFactor`。放弃新建自定义 USDZ 管线。
- **APK 打包与依赖红线（M1 首批修复）**：
  - 删除 `app/build.gradle.kts` 中传递引入 `androidx.compose.material:material:1.0.0` 的 `implementation(libs.androidx.ui.tooling)` 和 `debugImplementation(libs.androidx.ui.tooling.preview)`，确保 Debug/Release 运行时类路径 0 个 `androidx.compose.material*`。
  - 在 `android { }` 中添加 `androidResources { noCompress += listOf("usdz", "glb", "gltf", "bundle", "wav", "ogg") }`，确保模型与音频在 APK 中为 `Stored`。
- **场景级资源账本与 teardown**：`SceneResourceRegistry` 统一管理所有自建 `MeshResource`/`Material`/`ShapeResource`/`PhysicsMaterialResource`；`DisposableEffect.onDispose` 严格按顺序停事件 → 取消协程/订阅 → `unregisterSystem` → `root.destroy()` → 逐一 `close()` 自有资源 → `SoundPool.release()`。
- **音频方案**：Python 程序化合成原创无版权短 `.wav`（抓取、合成成功、首次发现、世界演化、错误轻敲、星海共鸣），通过 `SoundPool` 预加载、限流播放、支持一键静音（未在真机验证 `ObjectAudioComponent` 前不宣传头追空间音频）。

---

## 5. 软件架构：单一写入者与双生命周期

```text
鼠标点击 / 空间拖拽 / 三窗操作 / 独立演示队列
        │  统一 Command（附 sessionId, operationId, instanceId）
        ▼
单一纯 Kotlin GameStore ──▶ reduce() ──▶ 不可变 Snapshot(revision)
        ├─▶ 左窗 codex / 中上窗 graph / 右窗 log（只读订阅，关窗不毁状态）
        ├─▶ 后台单队列原子存盘（temp file + rename + backup + resetGeneration 防旧写回）
        └─▶ ECS SceneBridge（按 revision diff 增删改 3D 实体，消费一次性 VFX/SFX 事件）
               └─▶ ECS System（纯每帧动画：悬浮、飞合、岛屿升起、雨丝池、动物巡游、星幕淡入，不触发 Compose 重组）
```

代码包结构沿用工程实际路径（保留 `content/HomeStage.kt` 作为 Stage 宿主）：
- `com.genesislab.spatial.Main.kt`：注册 `DefaultStage` + 3 `WindowContainer`（`graph` / `codex` / `log`）
- `com.genesislab.spatial.core.*`：纯 Kotlin 领域层（`RecipeCatalog`、`GameStore`、`HintEngine`、`SaveRepository`）
- `com.genesislab.spatial.spatial.*`：`SceneResourceRegistry`、`GenesisSceneController`、`GenesisEcsSystem`、`SpatialInputController`、`GlbAssetLoader`
- `com.genesislab.spatial.audio.*`：`GenesisAudioEngine`（`SoundPool`）
- `com.genesislab.spatial.content.*`：`HomeStage.kt`（Stage + 唯一 `SpatialView` + Dock `AttachmentPanel`）、`CodexWindow.kt`、`GraphWindow.kt`、`LogWindow.kt`、`ThemeComponents.kt`

---

## 6. 44 小时冲刺路线图（以 `H0 = 12/17 13:00` 倒排）

> 每阶段均通过 **Codex（`gpt-6.3-astra` / `xhigh`）** 实施工程/建模/评审，DevBox 编译单测 + 本机模拟器验收 + 独立语义化 Git 提交。

| 阶段 | 时间窗口 | 核心交付 | 硬验收门禁（不达标即按红队表降级） |
| --- | --- | --- | --- |
| **M0（已完成）** | 已达成 | `pico-cli 1.0.0` + `stage` 脚手架 + DevBox 编译 + 模拟器运行 + 红队实证 | `dist/app-debug.apk` 安装启动通过；三窗与 GLB/星幕探针截图 verified |
| **M1** | **H0–H3** | 修复 Gradle（零 Material + `noCompress`）；将 40/60 候选配方与纯 Kotlin `GameStore`/`HintEngine`/原子存档落地并补全 JVM 单测 | Debug & Release 运行时类路径 0 Compose Material；`:app:testDebugUnitTest` 证明主干与全表均 40/40 可达、前 12 条跑通 0→7、坏档/重置/重复提交全绿 |
| **M2** | **H3–H6** | 落地三窗 `Main.kt`（`openedOnce` 守卫）+ `HomeStage` 唯一 `SpatialView` + 原生台座/四球 + Dock + `SceneResourceRegistry` + 改 `genesis_lab` 与 Mixed 元数据 | 模拟器无权限冷启 3 次均见完整三窗+台座+四球+Dock，把手不挡中心，单独关窗可从 Dock 恢复 |
| **M3** | **H6–H11** | 单指针点选 A→B 飞合 & 点选注入 + 单手拖拽磁吸预览 + 单次提交仲裁 + 失败弹性回退 | 模拟器鼠标连做 `水→海`、`水+土→泥`、`泥+土→岛→注入` 三轮零吞球、零幽灵球、点 UI 不误触 3D |
| **M4** | **H11–H15** | 三窗接入 `GameStore` 实时联动（图鉴生成、可执行分步提示、20 条历史、演化图谱）+ 原子自动存盘与安全重置 | 关窗重开与进程冷启后发现集合与阶段 100% 恢复；重置防延迟旧写回；提示永不推荐未解锁原料 |
| **M5（垂直切片门禁）** | **H15–H20** | Python 生成全部英雄 GLB（岛/树/动物/村落/星场）+ 8 阶段完整视觉演化 + 可逆星空终幕与字幕 + 原创短 WAV `SoundPool` + 独立内存 30s Demo 模式 | **H20 硬门禁（12/18 09:00）**：纯鼠标冷启新档手玩通关 0→7；30s Demo 录屏并回看 3 次且不污染正式存档；保存首个候选包与 SHA-256 |
| **M6（内容补齐、长稳与提交）** | **H20–H40** | H20–H28 补齐 40/60 视觉与专属 3D 应用图标、README/MIT/宣传图素材；H28–H34 同一候选包 ≥30 分钟连续长稳验收 + 首次有效提交；H34–H40 仅修阻断 | 同一候选包通过 30 分钟长稳矩阵 + 干净检出复建；GitHub Commit ID、SHA-256、平台图标/海报/详情图全部齐备 |
| **缓冲期** | **H40–H44** | 上传/私有库 Deploy Key 验证与应急修复缓冲 | `2026-12-19 09:00` 前确认最终有效提交回执 |

### 明确不做的范围（保护 44 小时交付质量）
- 不做真实流体模拟、刚体物理沙盒、AI 实时生成 3D 模型、多人联机、每元素独立高模、全图实时力导向布局、必须双手才可触发的终幕、举太阳调灯/云朵拉伸/沙漏加速（仅在 H20 门禁全绿后视余量决定是否作为 P1 补强单一真机桌面贴合）。
