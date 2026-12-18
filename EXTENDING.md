# Extending Genesis Lab · 二次开发与内容扩展指南

本文档面向基于 **创世实验台（Genesis Lab）** 进行二次开发的开发者，完整说明如何新增**元素（Element）**、**合成配方（Recipe）**、**额外风景（Bonus World Effect）**、**世界演化阶段 / 关卡（WorldStage）**、**房间级天象与音效**，以及如何复用本框架快速打造一个独立主题的 MR 空间作品（如节日番外版）。

> 构建环境与 PR 规范请先阅读 [CONTRIBUTING.md](CONTRIBUTING.md)。

---

## 1. 数据驱动架构总览

本项目的规则层与 3D 表现层严格解耦，扩展内容时只需沿着以下单向数据流修改对应文件：

```
app/src/main/assets/data/elements_recipes.json      # 元素、配方、里程碑、演示切片（唯一内容源）
        │
        ▼
core/alchemy/RecipeCatalog.kt                       # 启动时校验 schema、无序键、全图可达与无环 DAG
        │
        ├──▶ core/alchemy/GameStore.kt              # 唯一状态写入者（合成、投入世界、阶段推进、存档）
        ├──▶ core/alchemy/HintEngine.kt             # 「神谕」自动反推最短可合成提示（无需手写提示树）
        ├──▶ core/DemoDirector.kt                   # 按 primary 前 sliceCount 条自动执行 30s 演示
        ├──▶ content/windows/{Codex,Graph,Log}Window.kt  # SpatialUI 三窗自动渲染元素、图谱与风景进度
        └──▶ spatial/{GenesisSceneController,MicroWorld,RoomWeatherEffects}.kt  # 3D 模型、特效与微缩世界
```

---

## 2. 新增元素（Element）

### Step 1：在 `elements_recipes.json` 注册元素

编辑 [`app/src/main/assets/data/elements_recipes.json`](app/src/main/assets/data/elements_recipes.json)，在 `elements` 数组中添加一个对象：

```json
{
  "id": "mist",
  "nameZh": "雾",
  "nameEn": "Mist",
  "tier": 1,
  "category": "nature",
  "primaryColor": "#B0D8EE",
  "accentColor": "#E4F6FF",
  "emissive": false,
  "modelKey": "orb_mist",
  "descriptionZh": "一层轻纱，藏起了远岸。",
  "hintClueZh": "让升腾的暖意碰一碰冬日的棱角。",
  "bonusWorldEffect": null
}
```

**字段强约束**（由 [`RecipeCatalog.kt`](app/src/main/java/com/genesislab/spatial/core/alchemy/RecipeCatalog.kt) 在加载时校验，不满足会直接抛异常）：

| 字段 | 校验规则 |
| :--- | :--- |
| `id` | 必须匹配 `^[a-z][a-z0-9_]*$`（小写 `snake_case`，禁止连字符 `-`，因为 PICO `Entity.setName` 拒绝 `-`） |
| `tier` / `category` | 必须严格一一对应：`0=base`、`1=nature`、`2=ecology`、`3=life`、`4=cosmos`（见 [`ElementCategory`](app/src/main/java/com/genesislab/spatial/core/model/GenesisModels.kt)） |
| `primaryColor` / `accentColor` | 必须为大写 6 位十六进制 `#RRGGBB` |
| `modelKey` | 必须匹配 `^[a-z][a-z0-9_]*$`；可复用通用元素球 `orb_stone` / `orb_flame` / `orb_mist` / `orb_liquid` / `orb_bio` / `orb_metal`，或对应 `app/src/main/assets/models/<modelKey>.glb` |
| `descriptionZh` | 不超过 **24 个字符** |
| `bonusWorldEffect` | 必须显式存在该字段；无额外风景填 `null`，有风景填小写 `snake_case` 标识 |

### Step 2：为其添加至少一条主线配方（否则可达性校验失败）

在 `primary` 数组**末尾**（保持前 `sliceCount` 条顺序不变）追加至少一条能合成该元素的配方，例如：

```json
["steam", "ice", "mist"]
```

### Step 3：配置 3D 模型（可选）

- **快速复用**：直接使用 6 种内置通用球 `orb_*`，[`GenesisSceneController.kt`](app/src/main/java/com/genesislab/spatial/spatial/GenesisSceneController.kt) 会自动按 `primaryColor` / `accentColor` / `emissive` 着色。
- **专属 3D 模型**：
  1. 在 [`tools/generate_models.py`](tools/generate_models.py) 中新增 `elem_<id>` 的几何生成逻辑，并运行 `python3 tools/generate_models.py` 导出 `.glb` 与更新 [`manifest.json`](app/src/main/assets/models/manifest.json)；
  2. 或将外部创作的合法 `.glb` 放入 `app/src/main/assets/models/elem_<id>.glb`（尺寸单位为米，直径约 `0.07–0.09 m`），并确认 `.glb` 位于 `app/build.gradle.kts` 的 `androidResources.noCompress` 中。

### Step 4：指定合成特效与房间天象档位（可选）

打开 [`GenesisSceneController.kt`](app/src/main/java/com/genesislab/spatial/spatial/GenesisSceneController.kt) 中的 `SynthesisVfx.forElement(id)`：

- 未显式列出时默认走 `SUBTLE`（轻量粒子爆发）；
- 如需强冲击波与金色光柱，加入 `ICONIC` 分支；
- 如需触发全屋飘雪/雨幕/风暴/彩虹/日照/星群或雷击，映射到 `SNOW` / `RAIN` / `STORM` / `RAINBOW` / `SUNBURST` / `STAR_TEASE` / `LIGHTNING`。

### Step 5：同步数量校验与单元测试

由于生产配置带严密的数量回归护栏，增减元素后需要同步以下 4 处：

1. [`RecipeCatalog.kt`](app/src/main/java/com/genesislab/spatial/core/alchemy/RecipeCatalog.kt)：更新 `elements.size == 40`、`primary.size == 36`、`alternate.size == 24`（或改为 `>=` 下限校验以便自由扩展）。
2. [`RecipeCatalogTest.kt`](app/src/test/java/com/genesislab/spatial/RecipeCatalogTest.kt)：更新元素总数、各 `tier` 分布、`primary`/`alternate` 数量、无序组合对总数 $N(N+1)/2$ 和命中数。
3. [`SynthesisVfxTest.kt`](app/src/test/java/com/genesislab/spatial/SynthesisVfxTest.kt)：更新元素总数和对应的 VFX 路由集合。
4. [`GameStoreAndHintTest.kt`](app/src/test/java/com/genesislab/spatial/GameStoreAndHintTest.kt)：更新 `oracleAloneGuidesAllFortyDiscoveriesAndAllSevenInjections` 中的发现次数循环（`非基础元素数 + 里程碑数`）。

---

## 3. 新增配方（Recipe）

在 [`elements_recipes.json`](app/src/main/assets/data/elements_recipes.json) 中，配方分为两组：

- **`primary`（主线配方）**：决定默认推荐路径与全图最小可达闭环。**前 `sliceCount`（当前为 12）条**按先后顺序直接驱动「30s 演示」和教学节奏，新增普通配方时请追加到 `primary` **末尾**。
- **`alternate`（替代/惊喜配方）**：为同一产物提供更符合直觉的第二种组合（例如 `泥土 + 雷电 → 生命`、`云 + 太阳 → 彩虹`），供自由探索。

**必须满足的 4 条图论不变量**（由 `RecipeCatalog.validate()` 自动验证）：

1. **无序键唯一**：`["water", "fire", ...]` 与 `["fire", "water", ...]` 生成相同的 `RecipeKey`，禁止重复；允许同种元素两颗不同球合成（如 `["fire", "fire", "star"]`）。
2. **不能反合成基础元素**：`result` 不可属于 `BASE_IDS`（`water` / `fire` / `earth` / `wind`）。
3. **主图与全图均全可达**：仅凭 `primary` 从 4 个基础元素出发必须能推导到全部元素。
4. **严格无环（DAG）**：`primary + alternate` 合并后的依赖图不能存在任何环路（防止 `HintEngine` 陷入循环或出现逻辑悖论）。

改完后更新 `RecipeCatalog.kt` 与 `RecipeCatalogTest.kt` 的配方计数，运行 `./gradlew :app:testDebugUnitTest` 即可自动验证全部图论约束。

---

## 4. 新增额外风景（Bonus World Effect）

在《创世实验台》中，除了主线阶段外，任意元素都可以通过 `bonusWorldEffect` 在“投入微缩世界”时永久点亮一处额外风景（当前共 15 处）。新增一处风景共 4 步：

1. **绑定效果 ID**：在 [`elements_recipes.json`](app/src/main/assets/data/elements_recipes.json) 将目标元素的 `"bonusWorldEffect"` 设为唯一 `snake_case` 名称（如 `"aurora_ribbon"`）。
2. **添加图鉴中文名**：在 [`CodexWindow.kt`](app/src/main/java/com/genesislab/spatial/content/windows/CodexWindow.kt) 末尾的 `sceneryNames` 映射中追加 `"aurora_ribbon" to "北境极光"`（不加时会自动降级显示 `"<元素名>风景"`）。
3. **制作 3D 模型**：在 `tools/generate_models.py` 添加 `world_<name>.glb`（坐标系相对 `shore` 海平面原点，单位为米），重新生成模型清单。
4. **接入微缩世界表现**：在 [`MicroWorld.kt`](app/src/main/java/com/genesislab/spatial/spatial/MicroWorld.kt) 中：
   - 在 `init` 中调用 `layer("world_<name>", bonus = "aurora_ribbon", ...)` 注册图层与占位代理；
   - 如需动态动画（浮沉、旋转、闪烁粒子），在 `sync()` 缓存布尔开关，并在 `frame(dt, time)` 中使用预采样查找表（`samples(...)`）驱动，避免每帧分配临时对象。
5. **更新单测**：同步 [`RecipeCatalogTest.kt`](app/src/test/java/com/genesislab/spatial/RecipeCatalogTest.kt) 中的 `bonusWorldEffect` 数量断言。

---

## 5. 新增世界演化阶段 / 关卡（WorldStage）

本作的“关卡进度”由线性里程碑 `WorldStage` 驱动：玩家按顺序将每个里程碑元素投入微缩世界核心，依次点亮新的地貌层，直至最终阶段触发全屋终幕。

新增或重构阶段涉及以下 6 处联动点：

1. **定义阶段枚举**：编辑 [`GenesisModels.kt`](app/src/main/java/com/genesislab/spatial/core/model/GenesisModels.kt) 的 `WorldStage` 枚举，添加新阶段（`index` 连续递增，`titleZh`、`descriptionZh`、`injectionElementId`）。
   - 如果替换了最终终幕阶段（当前为 `WorldStage.COSMOS`），请全局搜索 `WorldStage.COSMOS` 并同步更新（主要在 `GameStore.kt`、`DemoDirector.kt`、`MicroWorld.kt`、`GenesisSceneController.kt`、`GraphWindow.kt`、`LogWindow.kt`）。
2. **同步里程碑列表与演示切片**：在 [`elements_recipes.json`](app/src/main/assets/data/elements_recipes.json) 中：
   - 将新阶段的 `injectionElementId` 按严格顺序写入 `milestones`（须与 `WorldStage.milestones` 完全一致）；
   - 确保 `primary` 的前 `sliceCount` 条配方能按序合成全部里程碑元素，并同步更新 `sliceCount`（以及 `RecipeCatalog.kt` 的 `sliceCount` 校验）。
3. **补充演化图谱简称**：在 [`GraphWindow.kt`](app/src/main/java/com/genesislab/spatial/content/windows/GraphWindow.kt) 的 `WorldStage.shortName` 补充 1 个字的节点简称（Kotlin 穷举 `when` 会在编译期自动提示）。
4. **挂接阶段 3D 地貌与动画**：在 [`MicroWorld.kt`](app/src/main/java/com/genesislab/spatial/spatial/MicroWorld.kt) 的 `init` 中调用 `layer("world_<stage_asset>", stage = <新阶段 index>, ...)`，并在 `sync()` / `frame()` 中控制阶段相关的粒子或环境演出。
5. **检查「30s 演示」节奏**：[`DemoDirector.kt`](app/src/main/java/com/genesislab/spatial/core/DemoDirector.kt) 会自动按 `milestones` 与 `primary.take(sliceCount)` 编排飞行演示；如阶段数量变化导致演示总时长超出 `28–32s`，可在 `DemoDirector.kt` 微调节拍延时，并同步更新 [`DemoDirectorTest.kt`](app/src/test/java/com/genesislab/spatial/DemoDirectorTest.kt)。
6. **升级存档版本号**：如果修改了已有阶段的 `injectionElementId` 或顺序，请将 `elements_recipes.json` 的 `contentVersion` 加 1，避免旧存档与新图谱冲突（`SaveRepository` 会据此安全隔离旧版存档）。

---

## 6. 新增房间级天象与程序化音效

### 新增房间级天象
编辑 [`RoomWeatherEffects.kt`](app/src/main/java/com/genesislab/spatial/spatial/RoomWeatherEffects.kt)：
1. 在 `RoomPhenomenon` 枚举新增类型（例如 `AURORA`）；
2. 在 `init` 中用 `layer("weather_<name>")`、`Cue(...)` 与自有 `MeshResource` / `UnlitMaterial` 构建几何体（所有资源经 `own(...)` 注册以确保 `close()` 时完整释放）；
3. 在 `trigger()` 选择降水通道（`precipitation`）或天空通道（`sky`），并在 `animate()` 编写基于预采样表的逐帧动画；
4. 在 `GenesisSceneController.kt` 的 `SynthesisVfx` 中把目标元素映射到新天象。

### 新增或替换空间音效
1. 在 [`tools/generate_audio.py`](tools/generate_audio.py) 添加新的合成函数并运行 `python3 tools/generate_audio.py`，生成 44.1 kHz 单声道 PCM16 `.wav` 到 `app/src/main/assets/audio/`；
2. 在 [`GenesisAudioEngine.kt`](app/src/main/java/com/genesislab/spatial/audio/GenesisAudioEngine.kt) 的 `SoundEffect` 枚举中注册文件名，并在对应事件回调处播放。

---

## 7. 基于本框架制作独立主题番外（例如节日主题 MR 作品）

如果要 Fork 本仓库做一个全新的独立主题作品（如“圣诞奇境 / 东方炼丹 / 海洋生态”），可以完整复用底层 ECS、裸手抓取、磁吸连线、三窗 SpatialUI、神谕提示与本地存档，只需替换内容层：

| 模块 | 改造内容 |
| :--- | :--- |
| 应用身份 | 修改 `app/build.gradle.kts` 的 `applicationId`、`versionCode`、`versionName` 与 `res/values/strings.xml` 应用名 |
| 基础四元素 | 修改 [`GenesisModels.kt`](app/src/main/java/com/genesislab/spatial/core/model/GenesisModels.kt) 的 `BASE_IDS` 与 `ElementCategory` |
| 元素与配方 | 重写 [`elements_recipes.json`](app/src/main/assets/data/elements_recipes.json)（将 `contentVersion` 设为 `1`） |
| 演化关卡 | 重写 `WorldStage` 枚举、`GraphWindow.kt` 简称与 `MicroWorld.kt` 各阶段 3D 图层 |
| 美术与音频 | 替换 `tools/generate_models.py` / `generate_audio.py` / `generate_icon.py`（或接入自定义 `.glb` / `.wav`） |
| 房间天象 | 在 `RoomWeatherEffects.kt` 定制主题天象（例如复用现有 `SNOW` 扩展为极光雪夜） |
| 回归验证 | 运行 `./gradlew :app:testDebugUnitTest` 验证图论无环/可达、神谕全通关、演示编排与存档恢复 |
