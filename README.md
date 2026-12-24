<div align="center">

<img src="docs/submission/icon_1024x1024.png" width="104" alt="创世实验台 Genesis Lab 图标" />

# 创世实验台 · Genesis Lab

**把一座从零诞生的微缩宇宙，放在你的桌面上**  
*Grow a universe on your table — a tabletop mixed reality sandbox built natively for PICO OS 6.*

[![Live Interactive Site](https://img.shields.io/badge/Live_Site-在线体验互动炼金台-E7AC51?style=for-the-badge&logo=githubpages&logoColor=white)](https://grayon.github.io/GenesisLab/)

![PICO Space Program 2026](https://img.shields.io/badge/PICO_Space_Program-2026-F59E0B)
![PICO Spatial SDK 6.3.4](https://img.shields.io/badge/PICO_Spatial_SDK-6.3.4-0EA5E9)
![Kotlin 2.1.20](https://img.shields.io/badge/Kotlin-2.1.20-7F52FF)
![Android API 35](https://img.shields.io/badge/Android-API_35_(arm64--v8a)-3DDC84)
![License: MIT](https://img.shields.io/badge/License-MIT-22C55E)

[**✦ 在线互动官网 (Live Demo)**](https://grayon.github.io/GenesisLab/) · [演示视频](#demo) · [实机画面](#screenshots) · [快速上手](#first-island) · [构建运行](#build) · [架构与二次开发](#architecture) · [评委速测与申报文案](docs/submission/SUBMISSION_FORM.md)

<br />

![创世实验台 · Genesis Lab，彩虹和星轨环绕桌面上的微缩岛屿](docs/submission/cover_landscape_1920x1080.png)

</div>

> **世界最初一无所有，直到你伸出了手。**

《创世实验台（Genesis Lab）》是 **PICO Space Program 2026** 参赛开源作品，一款专为混合现实打造的桌台微缩创世体验。将一座悬浮的天文实验台摆在你的客厅中，从最纯粹的「水、火、土、风」出发，亲手抓取、碰撞、融合万物——看着第一片海浪在掌前漾开，岛屿破水升起，草木成林、炊烟点亮，直至满屋繁星在四壁缓缓展开。

### 核心亮点 · Highlights

- **40 种元素 · 60 条创世配方**：水与火化作蒸汽，云与火唤来天雷，星辰与村落交汇出宇宙……自由探索 **36 条主线配方**与 **24 条替代配方**，随时翻阅星穹图鉴与「神谕」提示。
- **8 阶段微缩世界 · 15 处额外风景**：「合成」创造新元素，「投入世界」改写桌面地貌。亲眼见证空环一步步演化为海洋、雪山岛屿、雨云、森林、生灵、灯火村落与创世星海，还能亲手点亮火山、灯塔、城邦、彩虹等 15 处隐藏风景。
- **会呼吸的 V1.1.0 真实空间天象与特效**：42 个写实 PBR 3D 模型（77,036 三角面）搭配 **2D Navier-Stokes 32 帧流体模拟 3D 火焰**；暴雨黑幕穹顶下的 **36 段分形 3D 雷电**、先雾后光 6 秒体积丁达尔阳光、阴云天幕 172 片景深飞雪、220 道 24° 倾斜倾盆暴雨与高饱和实心主/副彩虹跃出桌面，洒满整个房间。
- **坐姿与站姿自适应（V1.1.1）。** 实验台会按头显首次有效位姿摆到身前。换个座位后，点「对齐身前」，或拖动台沿的发光把手调整位置。
- **双手合成与「眼追抓过来」。** 双手各从一个基础发射座取球，让两球在空中相碰即可合成。远处的球可以看准后捏住，向自己轻拉。
- **一键「30s 创世演示」**：在独立内存沙盒中一键纵览从空环到星海的完整演化，退出演示后原进度完好保留。
- **100% 离线开源 & 全程序化资产**：无云端 API Key 依赖，全部 42 个写实 PBR 3D 模型、2 张 Navier-Stokes 火焰帧序列贴图、17 种空间音效与分层空间图标均由仓库内 Python 脚本程序化生成，支持直接克隆与二次开发。

---

<a id="demo"></a>

## 🎬 演示视频 · 30s Video Demo

<div align="center">

[![创世实验台 30 秒实机演示动图（点击观看或下载 1080p 有声完整版）](docs/submission/demo_preview.gif)](https://github.com/Grayon/GenesisLab/releases/download/v1.0.0/GenesisLab_Promo_30s.mp4)

**▶ [观看 / 下载 30 秒 1080p 完整演示视频（含程序合成空间音效 · MP4）](https://github.com/Grayon/GenesisLab/releases/download/v1.0.0/GenesisLab_Promo_30s.mp4)**  
*（上方为 30 秒完整宣传片压缩动图预览，点击动图或链接可打开 GitHub Release `v1.0.0` 中的 1080p 原版有声视频）*

</div>

---

<a id="screenshots"></a>

## 📸 实机画面一览 · Screenshots

以下 5 张展示截图均为 PICO OS 6 模拟器 Vulkan 原生实录，未经后期修改：

| 初始工作台 · Workbench | 彩虹横跨微缩岛屿 · Rainbow Island |
| :---: | :---: |
| ![初始工作台与三窗暗夜玻璃 SpatialUI](docs/submission/screenshot_01_workbench.png) | ![横跨岛屿的高饱和 3D 彩虹](docs/submission/screenshot_02_rainbow_island.png) |
| **三窗暗夜玻璃 SpatialUI**：左窗图鉴、中上演化图谱、右窗手记与控制环绕 73.7 cm 桌面台座 | **高饱和彩虹拱桥**：`云 + 太阳 → 彩虹`，锚定微景中心，造岛后横跨整座海岛 |

| 天降 3D 雷电 · Lightning Strike | 灯火村落与码头 · Village & Lighthouse |
| :---: | :---: |
| ![从空中劈向台座的分叉闪电](docs/submission/screenshot_03_lightning_strike.png) | ![微缩海岛上的灯火村落、木桥与灯塔](docs/submission/screenshot_04_village.png) |
| **36 段分形 3D 闪电 + 暴雨黑幕**：`云 + 火 → 雷电` 瞬间拉暗天幕并自上空劈向台座，配程序雷声 `sfx_thunder.wav` | **阶段 7/8 灯火人间**：村屋炊烟亮灯、木桥跨溪、岸边单光束灯塔旋转扫光，生态与文明并存 |

<div align="center">

![创世星海终幕，星轨越过桌沿展开全空间星幕](docs/submission/screenshot_05_cosmic_finale.png)

**阶段 8/8 创世星海 · Cosmic Finale**：投入「创世宇宙」后，星幕越过桌沿向四壁铺开，浮现终幕字幕——*「世界最初一无所有，直到你伸出了手。」*

</div>

<details>
<summary>🖼️ 展开查看竖版主视觉海报与 Release 全流程通关实证图</summary>

<br />

| 竖版主视觉海报 · Portrait Poster | Release 通关实证（阶段 8/8）· Playthrough Proof |
| :---: | :---: |
| <img src="docs/submission/poster_portrait_1080x1440.png" width="360" alt="创世实验台竖版宣传海报" /> | ![Release 全流程通关验证截图](docs/submission/playthrough_verified_stage7.png) |

完整自动化通关报告见 [PLAYTHROUGH_TEST_REPORT.md](docs/submission/PLAYTHROUGH_TEST_REPORT.md)。

</details>

---

<a id="first-island"></a>

## 🏝️ 第一次造岛 · First island

1. 从前方台座或左侧图鉴取出**水**，点选水球，再点「投入世界」。空环里会出现海面。
2. 再取**水**和**土**。抓起其中一颗，向另一颗拖动，看到磁吸连线后松手，得到**泥土**。也可以依次点选两颗球。
3. 另取一颗**土**，与泥土合成**岛屿**。把岛屿拖向世界核心，看到投入提示后松手，岛岸就会从海中升起。

**想先看全程？** 点前方操作栏或右窗的「30s 演示」。引导演示（Guided Demo）在独立内存会话中走完八个阶段，停在星海终幕。点「退出演示」或终幕的「回到实验台」，即可恢复演示前的台面与存档。

## ✋ 空间玩法 · Spatial play

- **坐姿与站姿。** 启动后，实验台按首次有效头部位置和朝向摆放，之后转头时保持固定。换座位或起身后，点前方操作栏或右窗「控制」中的「对齐身前」。该操作保留缩放比例。拖动台沿下方的青色发光把手可左右、上下、前后移动实验台，松手固定。
- **桌面微景。** 台座模型直径 67 cm，按 1.10× 展示，默认直径为 **73.7 cm**。双手捏住世界核心并拉开或合拢，可调整大小。也可以打开右窗「控制」，切换 **0.8× / 1.0× / 1.3×** 预设，以 5 cm 为单位调整高度和远近。1.0× 对应默认展示尺寸。
- **抓取与点选。** 启动后实验台外圈的 **8 槽行星旋转轮盘** 会自动备妥 6 颗元素球并缓缓旋转（始终保留 2 个空槽供神谕「取出原料」、图鉴与 4 座发射座使用），每 10 秒智能轮换未锁定且非新合成（28 秒保护）的空闲元素并保留可合成配对（含 `水+水`、`火+火` 等同种配方）；拖入右外侧下方的 **3D 炼金回收星璇** 悬停 0.22 s 亮起后松手即可回收单颗元素球，合成与投入世界始终优先于回收。支持单手拖球、双手碰球、直接捏合与触碰无缝切换、依次点选两球，或选中后点「投入世界」。
- **眼追抓过来。** 设备支持注视捏合时，看向远处的球并短捏（`< 180 ms`）即可点选，轻拉手指 `1.4 cm` 或稳住按满 **160 ms** 即可将球水平滑至捏合手指前方约 **15 cm** 的舒适视线高度（同源头手相对坐标转换，兼容地面原点与头部原点模式及扶手低手位，绝不掉向地面），随后由实测手部位移（水平 `1.15×` 舒展增益）平滑跟随，同时保留实验台高度下限保护与至少 36 cm 眼部安全球。无手追数据时在 0.18 s 内平滑滑入胸前安全区并过滤射线跳变。
- **三窗联动。** Celestial Alchemist Dark Glass 界面采用 **100% SpatialUI** 和 `PicoTheme`，不使用 `androidx.compose.material*`。左窗图鉴可反复取出已发现的元素，中上图谱指向下一阶段，右窗手记保留最近 20 次成功合成。「神谕」可逐步揭示意象、第一味原料和完整配方。点操作栏「窗口」可恢复三窗。

台面最多容纳 8 颗球。每次成功合成会消耗两个实例，同种配方也要取两颗。「清空台面」只移走球，「重置进度」需要二次确认。

## ⚡ 三档合成特效 · Synthesis effects

按元素划分三档视觉反馈。合成时立即播放特效，把对应元素投入世界后才会推进主线或点亮风景。

| 档位 | 元素数 | 典型表现 |
| :--- | ---: | :--- |
| **轻量反馈 · Subtle** | 20 | 普通组合在合成点给出短促反馈，方便连续试配 |
| **标志演出 · Iconic** | 11 | 如 `火 + 土 → 熔岩`，碎片迸发，金色光柱从台座升起 |
| **天气与天象 · Weather & celestial** | 9 | 雷电从上方击向桌面，高饱和彩虹跨过岛屿；雨、雪、风暴、阳光迸发与短暂星光延伸到房间 |

## 🌌 八阶段演化 · World evolution

从初始空环到创世星海，主线用到 12 次合成和 7 次投入。阶段编号为 **0 → 7**，图谱显示 **1/8 → 8/8**。按表中顺序投入，所需旧原料可从图鉴再次取出。

| 阶段 | 世界 | 新用到的主配方 | 投入 | 可见变化 |
| :---: | :--- | :--- | :---: | :--- |
| 0（1/8） | 空 · 初始空环 | 初始拥有水、火、土、风 | — | 空环亮起 |
| 1（2/8） | 海 · 沧海初生 | 直接取水 | 水 | 海面铺开，涟漪荡漾 |
| 2（3/8） | 岛 · 岛屿升起 | 水 + 土 → 泥土<br>泥土 + 土 → 岛屿 | 岛屿 | 岩岸从海面升起 |
| 3（4/8） | 雨 · 云雨降临 | 水 + 火 → 蒸汽<br>蒸汽 + 风 → 云<br>云 + 水 → 雨 | 雨 | 云层聚拢，细雨落岛 |
| 4（5/8） | 林 · 草木萌发 | 土 + 雨 → 植物 | 植物 | 树群长出，岛面转绿 |
| 5（6/8） | 灵 · 万物苏醒 | 植物 + 水 → 生命 | 生命 | 灵鹿和飞鸟出现 |
| 6（7/8） | 村 · 灯火人间 | 生命 + 土 → 旅者<br>旅者 + 岛屿 → 村落 | 村落 | 村屋亮灯，灯塔出现 |
| 7（8/8） | 星 · 创世星海 | 火 + 火 → 星辰<br>星辰 + 星辰 → 星系<br>星系 + 村落 → 创世宇宙 | 创世宇宙 | 星幕展开，终幕字幕浮现 |

**风景支线**从第一次投入水后开放。图鉴里的「★ 创世」标记主线元素，「✦ 风景」标记可改变海岛的元素。试试用两颗水合成海洋，再投入世界增强浪花。每种风景点亮一次，独立计入 15 项收集进度。

**星海可以重访。** 点「回到实验台」会收起星幕，保留阶段 7（8/8）和所有发现。之后可继续合成、点亮风景，也可从「控制」选择「重播星海」。

---

<a id="build"></a>

## 🛠️ 运行与测试 · Build and run

项目使用 PICO Spatial SDK **6.3.4**、Kotlin **2.1.20**、Android Gradle Plugin **8.13.2** 和 Gradle Wrapper **8.13**。应用包名为 `com.genesislab.spatial`，仅打包 `arm64-v8a`，编译、最低和目标 Android API 均为 **35**。应用 **100% 离线运行**，不依赖云端 API Key 或外部资产下载。

### 标准本地构建 · Standard local build（推荐开源二次开发使用）

在任意已安装 **JDK 17** 与 **Android SDK 35**（Platform 35 + Build-Tools 35.x）的 macOS / Linux / Windows 机器上，可直接通过标准 Gradle Wrapper 完成单测与打包：

```bash
# 1. 配置 Android SDK 路径（或设置 ANDROID_HOME 环境变量）
printf "sdk.dir=%s\n" "${ANDROID_HOME}" > local.properties

# 2. 运行 JVM 单元测试（配方拓扑、状态机、神谕、演示与存档）
./gradlew :app:testDebugUnitTest

# 3. 构建 Debug APK（产物位于 app/build/outputs/apk/debug/app-debug.apk）
./gradlew :app:assembleDebug

# 4. 安装并启动到已连接的 PICO 设备或模拟器
pico-cli app install app/build/outputs/apk/debug/app-debug.apk --replace --grant-permissions
pico-cli app launch com.genesislab.spatial
```

### 可选：远端 Linux 构建机工作流 · Remote DevBox build（作者开发环境）

如果本地机器未安装 Android SDK，也可复用仓库附带的远端同步构建脚本：

- 本地使用 Bash、SSH 和 rsync，在 PICO CLI 中选好兼容的 PICO 设备或模拟器。构建与 JVM 单测由 Linux DevBox 执行。
- 构建机安装 JDK 17、Android SDK Platform 35 和 Android SDK Build-Tools，保证能访问 [项目配置的依赖仓库](settings.gradle.kts)。
- 在构建机的登录 Shell 中设置 `JAVA_HOME` 和 `ANDROID_HOME`。若只设置了 `ANDROID_SDK_ROOT`，[构建脚本](scripts/build-devbox.sh) 也会读取该路径。默认在构建机的 `$HOME/.cache/genesislab-build` 中同步和构建，脚本会写入远端 `local.properties`。
- 将下面两个占位符换成自己的主机别名和**专用同步目录**。脚本使用 `rsync --delete`，会删除目标目录内本地没有的非排除文件。不要指向共享目录或唯一工作副本。

```bash
export DEVBOX_HOST='<devbox-host>'
export REMOTE_DIR='<absolute-path-to-dedicated-build-directory>'

bash scripts/build-devbox.sh :app:testDebugUnitTest
bash scripts/build-devbox.sh :app:assembleDebug
```

也可运行 `bash scripts/deploy-emulator.sh`，一次完成远端 Debug 构建、本地安装和启动。复测时先运行「30s 演示」，退出后检查原进度，再按上文分别试一次点选、拖拽和缩放。

### Release 签名与校验

[应用配置](app/build.gradle.kts) 当前为 `versionName = "V1.1.5"`、`versionCode = 8`。Release 保持 `isMinifyEnabled = false`，避免未经验证的压缩规则影响 JNI 和反射。`usdz`、`glb`、`gltf`、`bundle`、`wav`、`ogg` 均列入 `androidResources.noCompress`。

正式签名需要在执行 Gradle 的登录 Shell 中安全注入以下四项（密钥库请放在 Git 仓库和远端同步目录之外）：

| 变量 | 内容 |
| :--- | :--- |
| `GENESIS_KEYSTORE_PATH` | 密钥库的绝对路径 |
| `GENESIS_KEYSTORE_PASSWORD` | 密钥库密码 |
| `GENESIS_KEY_ALIAS` | 发布密钥别名 |
| `GENESIS_KEY_PASSWORD` | 发布密钥密码 |

四项都未设置时，Release 使用 Debug 证书签名，仅用于安装预览。只要设置了任一项，就必须全部非空，否则配置会报错。

```bash
# 检查 Release 单测与运行时依赖树，确认没有 androidx.compose.material* 依赖
./gradlew :app:testReleaseUnitTest
./gradlew :app:dependencies --configuration releaseRuntimeClasspath

# 构建并验证 Release APK 签名
./gradlew :app:assembleRelease
apksigner verify --verbose --print-certs app/build/outputs/apk/release/app-release.apk
```

---

<a id="architecture"></a>

## 🏗️ 架构总览 · Architecture

```text
app/src/
├── main/
│   ├── AndroidManifest.xml                  Mixed Stage 与启动入口
│   ├── java/com/genesislab/spatial/
│   │   ├── Main.kt                          场景和三窗注册
│   │   ├── platform/                        应用与 Activity 生命周期
│   │   ├── content/                         HomeStage 和 windows/ 三窗界面
│   │   ├── core/                            GenesisRuntime、DemoDirector
│   │   │   ├── alchemy/                     GameStore、RecipeCatalog、HintEngine
│   │   │   ├── json/、model/                 数据解析与状态模型
│   │   │   └── persistence/                 本地存档及备份
│   │   ├── spatial/                         ECS、微景、合成、闪电和房间天气
│   │   └── audio/                           GenesisAudioEngine
│   ├── assets/                              data/、models/、audio/
│   └── res/                                 分层启动图标与资源
└── test/java/com/genesislab/spatial/        JVM 单元测试
scripts/                                     DevBox 构建和本地部署
tools/                                       程序化资产与提交素材脚本
docs/submission/                             双语表单、图标、封面、海报、动图和五张截图
```

| 层 | 入口与职责 |
| :--- | :--- |
| 空间容器 | [Main.kt](app/src/main/java/com/genesislab/spatial/Main.kt) 用 `DefaultStage` 承载无界 MR 实验台，注册三个独立的 Planar `WindowContainer`。全部 2D 界面使用 SpatialUI 和 `PicoTheme` |
| 三窗联动 | [左窗图鉴](app/src/main/java/com/genesislab/spatial/content/windows/CodexWindow.kt)和[右窗手记、神谕与控制](app/src/main/java/com/genesislab/spatial/content/windows/LogWindow.kt)各为 360 × 420 dp。[中上图谱](app/src/main/java/com/genesislab/spatial/content/windows/GraphWindow.kt)为 480 × 188 dp，也是左右窗的定位基准 |
| 规则与会话 | [GameStore](app/src/main/java/com/genesislab/spatial/core/alchemy/GameStore.kt) 是游戏状态的单一写入者。场景和窗口提交命令、订阅不可变的 `GameSnapshot`。手势和控制页共用 `ui.deskScale` |
| 实时场景 | [HomeStage](app/src/main/java/com/genesislab/spatial/content/HomeStage.kt) 在 `SpatialView` 初始化时挂载场景。[GenesisEcsSystem](app/src/main/java/com/genesislab/spatial/spatial/GenesisEcsSystem.kt) 在主线程逐帧更新吸附、合成特效和微缩世界 |
| 资源账本 | [SceneResourceRegistry](app/src/main/java/com/genesislab/spatial/spatial/SceneResourceRegistry.kt) 按场景复用网格、材质和碰撞形状。场景关闭时取消订阅与任务、注销系统、销毁实体并释放自有资源 |
| 本地进度 | [SaveRepository](app/src/main/java/com/genesislab/spatial/core/persistence/SaveRepository.kt) 保存发现、里程碑、风景和手记，主档损坏时尝试备份。冷启动后可从图鉴重新取球 |

## 🧪 数据驱动合成与二次开发 · Recipe graph

[元素与配方 JSON](app/src/main/assets/data/elements_recipes.json) 包含 4 个基础元素和 36 个可合成元素。36 条主配方覆盖全图，24 条替代配方提供其他路径。键由两个原料 ID 排序得到，水 + 土与土 + 水等价。8 条同种配方都需要两个不同的球实例。

[RecipeCatalog](app/src/main/java/com/genesislab/spatial/core/alchemy/RecipeCatalog.kt) 在加载时检查引用、无序键唯一性、可达性和环路。前 12 条主配方按顺序可以解锁全部主线元素，供演示使用。[HintEngine](app/src/main/java/com/genesislab/spatial/core/alchemy/HintEngine.kt) 从目标反向逐层查找，优先推荐原料已知、产物尚未发现的近邻配方。关于**新增元素、配方、额外风景、世界演化阶段（关卡）、房间天象与独立主题番外改造**的完整步骤，请参阅 **[EXTENDING.md](EXTENDING.md)**，贡献与 PR 规范见 [CONTRIBUTING.md](CONTRIBUTING.md)。

### 示例扩展 · Add an element

下面的「雾」是扩展示例，未计入当前 40 种元素。把对象追加到 `elements`，再把 `["steam", "ice", "mist"]` 追加到 `primary` 末尾，保留前 12 条的顺序。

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

1. **检查数据约束。** ID 使用小写字母开头，后续可含数字和下划线。层级 0–4 分别对应 `base`、`nature`、`ecology`、`life`、`cosmos`。颜色采用大写 `#RRGGBB`，描述不超过 24 个字符。示例复用已有模型。若新增风景效果，还要在 [MicroWorld.kt](app/src/main/java/com/genesislab/spatial/spatial/MicroWorld.kt) 实现表现，并在图鉴补上风景名称。
2. **同步更新数量校验。** 为新增元素指定特效档位，更新对应分档测试。将 `RecipeCatalog.validate()` 的元素数和主配方数改为 41 和 37。[RecipeCatalogTest](app/src/test/java/com/genesislab/spatial/RecipeCatalogTest.kt) 中的分类数量改为 `[4, 11, 10, 8, 8]`，元素数、主配方数和配方总数分别改为 41、37 和 61。含同种组合的无序对从 820 增至 861，命中数从 60 增至 61。[GameStoreAndHintTest](app/src/test/java/com/genesislab/spatial/GameStoreAndHintTest.kt) 的神谕遍历改为 37 次发现加 7 次投入。
3. **重新生成并验证。** 运行 `python3 tools/generate_models.py` 更新模型元数据，再运行 `./gradlew :app:testDebugUnitTest`（或 `bash scripts/build-devbox.sh :app:testDebugUnitTest`）。确认主配方图和完整图都能从四个基础元素到达全部元素，拓扑检查无环，演示、神谕和存档测试通过。

修改已有 ID 或配方时要考虑旧存档。加载器会核对 `contentVersion` 和历史配方，版本不匹配的存档无法直接恢复。

## 🎨 程序化资产 · Procedural assets

模型、音效和图标均由仓库内的 Python 标准库脚本生成，无需下载第三方模型、音频采样或图标素材。生成结果随仓库提供，正常构建可直接使用。以下命令会重新写入对应资源。

| 在仓库根目录执行 | 生成内容 | 自检 |
| :--- | :--- | :--- |
| `python3 tools/generate_models.py` | 42 个 GLB，覆盖元素造型、台座、海岛和星幕。尺寸以米为单位，模型清单见 [manifest.json](app/src/main/assets/models/manifest.json) | 模型键覆盖、三角形方向、法线和地形接触点 |
| `python3 tools/generate_models_realistic.py` | 独立生成 42 个写实微缩模型和清单，默认写入 `tools/realistic_models/`，不替换应用内模型 | PBR 材质、内嵌纹理、面数与地表接触点 |
| `python3 tools/generate_audio.py` | 9 个 44.1 kHz 单声道 PCM16 WAV，含雷声，用振荡器、噪声、包络与回声合成，由 `SoundPool` 播放 | 回读采样、声道、峰值和首尾静音 |
| `python3 tools/generate_icon.py` | 1024 × 1024 的星盘背景、浮岛晶石前景及各层 SDF，另含平面启动图标 | PNG 数据、尺寸与距离场遮罩 |

## 📦 提交素材 · Submission pack

[双语表单与上传清单](docs/submission/SUBMISSION_FORM.md) 可直接用于填写比赛资料。图标沿用启动图，横版封面与竖版海报使用游戏截图合成。五张展示截图保留 Vulkan 原图。已有素材可用 Python 3 标准库直接检查：

```bash
python3 tools/generate_submission_assets.py --check
```

如需重做宣传图，在装有 Swift 命令行工具的 macOS 上，将 `--source-dir` 指向包含六张原始截图的目录。脚本通过 Core Graphics 和 Core Text 排版，不依赖 Pillow。源文件名见 [素材清单](docs/submission/SUBMISSION_FORM.md#assets)。

```bash
python3 tools/generate_submission_assets.py --source-dir /path/to/vulkan-captures
```

## 📄 许可 · License

Copyright (c) 2026 Grayon. Released under the [MIT License](LICENSE). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for SDK and dependency notices, and [CONTRIBUTING.md](CONTRIBUTING.md) for secondary development guidelines.
