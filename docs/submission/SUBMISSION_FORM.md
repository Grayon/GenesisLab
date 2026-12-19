# PICO Space Program 2026 · 创世实验台 / Genesis Lab

**Grayon** · `com.genesislab.spatial` · V1.1.0 · Android `V1.1.0` (`3`) · PICO Spatial SDK `6.3.4`

[中文文案](#zh) · [English copy](#en) · [素材 / Assets](#assets) · [上传清单 / Pre-upload checklist](#checklist)

<a id="zh"></a>

## 中文申报文案

### 应用名称

创世实验台

### 一句话标语（≤ 30 字符）

把一座从零诞生的微缩宇宙，放在你的桌面上

### 简介（≤ 150 字符）

从水、火、土、风出发，伸手配对，探索 40 种元素和 60 条配方。让海岛从桌面升起，让雷电落在手边，再看村落的灯火融入满屋星海。亲手推进 8 个阶段，点亮 15 处额外风景，或一键观看 30 秒引导演示。

### 产品详述

在合成游戏里，水和土相遇，往往只会点亮图鉴里的一个格子。我们想知道，如果那团泥土能长成一座可以俯身细看的岛，玩家会想把什么放上去？《创世实验台》把这个问题搬到了混合现实的桌面上。

先把一滴水投入空环，铺出海面。再将水和土合成泥土，添一颗土，岛屿就诞生了。把岛屿送入世界核心，山脊会从水面升起。合成决定你能创造什么，投入决定世界何时改变。四种基础元素沿着 36 条主配方和 24 条替代配方，组成一张包含 40 种元素的发现图。已经发现的元素可以随时从图鉴取回，留给下一次试验。

实验台按原模型的 1.10 倍展示，默认直径 73.7 厘米。单手抓起元素球，在三维空间里拖向另一颗，磁吸连线会指明配对对象。松手即可合成，也可以依次点选两颗球。双手捏合能改变微景大小，控制面板另有 0.8×、1.0× 和 1.3× 三档预设。左侧图鉴、中上方演化图谱和右侧手记同步更新，卡住时可向「神谕」逐步索取线索。

合成反馈分为三档，并配有 17 种程序化空间音效（拾取、磁吸吸附、元素合成、雷鸣与环境音）。20 种元素采用轻量反馈，11 种拥有专属演出，例如 42 个精细 PBR 3D 模型（总计 77,036 三角面）搭配 2D Navier-Stokes 32 帧流体模拟的 3D 火焰、以及熔岩迸发时升起的金色光柱。另有 9 种带来沉浸式全屋天气与天象：36 段分形雷电配合暴雨黑幕穹顶从上空劈向台座并伴随程序合成雷声；高饱和实心主虹与淡雅副虹横跨微景上方；先雾后光的 6 秒体积丁达尔阳光、阴云天幕下 172 片景深飞雪、140 道晴雨与 220 道 24° 倾斜倾盆暴雨、以及带流星的漫天星光，将视线自然引向整个房间。完整互动展示详见 [在线官网 (Live Demo)](https://grayon.github.io/GenesisLab/) 与 [30 秒动态预览](demo_preview.gif)。

从空环、海洋、岛屿、云雨、草木、生命、村落到星海，七次关键投入串起八个阶段。沿途还能点亮 15 处额外风景。最后一次投入后，星轨越过桌沿，字幕浮现——「世界最初一无所有，直到你伸出了手。」收起星幕，岛上的灯依然亮着。你可以继续试配，也可以重播终幕。

项目采用 Kotlin 和 PICO Spatial SDK 6.3.4。Mixed 模式的 DefaultStage 承载无界场景，三个独立窗口使用 Celestial Alchemist Dark Glass 风格的 SpatialUI。GameStore 统一处理合成与投入，ECS 系统逐帧更新磁吸、特效和微景，场景内复用网格与材质。30 秒引导演示使用独立的内存会话，不改写玩家存档。

### 评委速测指南

1. **一键看完主线。** 点台面前方操作栏或右窗下方的「30s 演示」。约 30 秒后，观察村落上空展开的星幕。点「回到实验台」恢复原进度，中途也能点「退出演示」。请退出演示后再手动试配。
2. **试一次抓取与造岛。** 新档先取水，点选水球再点「投入世界」。重新取水和土，捏住一颗拖近另一颗，磁吸连线出现后松手。用得到的泥土再配一颗土，得到岛屿。把岛屿拖到核心，看到投入提示后松手。也可依次点两颗球合成，选中产物后点「投入世界」。
3. **让雷电击中台座。** 确认「音效」已开。水 + 火 → 蒸汽，蒸汽 + 风 → 云，云 + 火 → 雷电。最后一对合成时即可看到闪电、听到雷声，无需投入。
4. **让彩虹跨过岛屿。** 取两颗不同的火球。火 + 火 → 星辰，星辰 + 火 → 太阳，云 + 太阳 → 彩虹。上一步已消耗云，从左侧图鉴再取一颗即可。若尚未解锁云，先做雷电路线的前两步。合成时先看彩虹，随后可将彩虹投入世界，查看风景计数。
5. **缩放微景。** 双手在世界核心上捏住，拉开放大，合拢缩小，松手结束。单指针可在右窗「控制」切换 0.8×、1.0× 或 1.3×。若面板已关闭，点前方操作栏「窗口」。

<a id="en"></a>

## English submission copy

### App name

Genesis Lab

### Tagline (≤ 30 characters)

Grow a universe on your table

### Short summary (≤ 150 characters)

Combine elements by hand in mixed reality. Discover 60 recipes, raise an island, and watch a tabletop village light up beneath a sky of your own.

### Full product description

In a crafting game, mixing water and earth often fills a square in a collection. What if you could lean over the table and see the coastline that grew from that handful of mud? Genesis Lab began with that question.

Drop water into an empty ring to make a sea. Mix water with earth, add more earth to the mud, then lower the island you just made into the world. A ridge breaks the surface. Crafting gives you something new to try, and placing it in the world lets you decide when the landscape changes. Starting with Water, Fire, Earth and Wind, you can discover 40 elements through 36 primary recipes and 24 alternatives. Take another copy of any discovery from the encyclopedia whenever you want to experiment.

The diorama starts at 1.10 times its model size, 73.7 cm across. Grab an orb and move it through space. A magnetic tether shows which neighbour it will combine with when you release it. You can also tap two orbs in sequence. Pinch with both hands to resize the scene, or choose 0.8×, 1.0× or 1.3× in Controls. Three dark-glass windows keep your collection, evolution path and recent recipes in view. Ask the oracle for one clue at a time.

Effects come in three tiers, backed by 17 procedurally synthesized spatial WAV cues covering grab, magnetic lock, elemental bursts, thunder, and ambience. Twenty elements use subtle cues, while eleven deliver signature moments—paired with 42 realistic PBR 3D models (77,036 triangles), a 2D Navier-Stokes 32-frame fluid-simulated 3D flame, and a rising gold column on lava bursts. Nine elements trigger full-room weather and celestial events: a 36-segment fractal lightning bolt strikes the workbench under a storm-blackout sky dome with procedural thunder; a high-saturation solid rainbow and faint secondary bow span the miniature island; a two-stage fog-first volumetric Tyndall sunburst, a winter overcast dome with 172 multi-depth snowflakes, upright rain (140 streaks) and a 220-streak torrential slanted storm with ceiling clouds, plus astronomical starlight and meteors reach out into the room. See the live interactive showcase at [grayon.github.io/GenesisLab](https://grayon.github.io/GenesisLab/) and [demo_preview.gif](demo_preview.gif).

Seven offerings take the world through eight stages, from an empty ring to an ocean, an island, rain, greenery, wildlife, a village and finally a starfield. You can add 15 optional landscape features along the way. As the stars spread beyond the table, the closing words appear in Chinese. “At first there was nothing. Then you reached out.” Fold the sky away and the village lights stay on. Keep experimenting or replay the finale.

Genesis Lab uses Kotlin and PICO Spatial SDK 6.3.4. A mixed reality DefaultStage hosts the unbounded scene. Three independent SpatialUI windows share the Celestial Alchemist Dark Glass design. GameStore processes crafting and world changes. An entity-component-system loop updates attraction, effects and the diorama each frame, reusing meshes and materials for the life of the scene. The 30-second Guided Demo runs in a separate in-memory session and leaves your save intact.

### Judge quick-test guide

1. **See the full journey with one tap.** Select **30s 演示** (Guided Demo) on the front dock or at the bottom of the right window. After about 30 seconds, the sky fills with stars. Tap **回到实验台** (Return to Workbench) to restore your session, or **退出演示** (Exit Demo) to leave early. Exit before trying the recipes below.
2. **Grab an orb and raise an island.** On a fresh save, take Water, select the orb and tap **投入世界** (Add to World). Take another Water and an Earth. Pinch and drag one towards the other, then release when the tether appears. Combine the resulting Mud with another Earth. Drag the Island to the core and release when prompted. For single-pointer play, tap the two orbs in turn, then select the result and tap **投入世界**.
3. **Call down lightning.** Turn on **音效** (Sound). Water + Fire → Steam, Steam + Wind → Cloud, Cloud + Fire → Lightning. Watch and listen as you finish the last pair. The strike happens immediately.
4. **Span the island with a rainbow.** Start with two separate Fire orbs. Fire + Fire → Star, Star + Fire → Sun, Cloud + Sun → Rainbow. Lightning consumed your Cloud, so take another from the left encyclopedia. If Cloud is still locked, follow the first two steps of the Lightning recipe. Watch the arc appear, then add Rainbow to the world to see the landscape counter advance.
5. **Change scale.** Pinch the core with both hands. Move your hands apart to enlarge it or together to shrink it, then release. With one pointer, choose 0.8×, 1.0× or 1.3× under **控制** (Controls) on the right. Tap **窗口** (Windows) on the dock to reopen closed panels.

<a id="assets"></a>

## 上传素材 / Upload assets

封面和海报为宣传合成图，取自 V1.1.0 终幕台座、实心彩虹与流体火焰、36 段雷电光柱及图标晶石。五张展示截图均为未经修改的 V1.1.0 Vulkan 原图。

The cover and poster combine the V1.1.0 finale diorama, solid rainbow and fluid fire, 36-segment lightning pillar, and icon crystal. The five gallery PNGs are unedited V1.1.0 Vulkan captures.

| 上传用途 / Slot | PNG | 像素 / Pixels | 设计源文件 / Source |
| --- | --- | --- | --- |
| 图标 / Icon | [icon_1024x1024.png](icon_1024x1024.png) | 1024 × 1024 | [ic_spatial_launcher.png](../../app/src/main/res/mipmap-xxxhdpi/ic_spatial_launcher.png) |
| 横版封面 / Cover | [cover_landscape_1920x1080.png](cover_landscape_1920x1080.png) | 1920 × 1080 | V1.1.0 `live_m6_finale.png` + `live_m8_rainbow_diorama.png` + `live_m7_iconic.png` + icon |
| 竖版海报 / Poster | [poster_portrait_1080x1440.png](poster_portrait_1080x1440.png) | 1080 × 1440 | 同上 / Same sources |
| 01 实验台 / Workbench | [screenshot_01_workbench.png](screenshot_01_workbench.png) | 1920 × 1080 | V1.1.0 `live_m6_stage0_v2.png` |
| 02 彩虹岛 / Rainbow island | [screenshot_02_rainbow_island.png](screenshot_02_rainbow_island.png) | 1920 × 1080 | V1.1.0 `live_m8_rainbow_diorama.png` |
| 03 雷电 / Lightning | [screenshot_03_lightning_strike.png](screenshot_03_lightning_strike.png) | 1920 × 1080 | V1.1.0 `live_m6_lightning.png` |
| 04 村落 / Village | [screenshot_04_village.png](screenshot_04_village.png) | 1920 × 1080 | V1.1.0 `live_m6_village.png` |
| 05 星海 / Cosmic finale | [screenshot_05_cosmic_finale.png](screenshot_05_cosmic_finale.png) | 1920 × 1080 | V1.1.0 `live_m6_finale.png` |
| 动态预览 / Demo GIF | [demo_preview.gif](demo_preview.gif) | 640 × 360 | 截取自 V1.1.0 `dist/GenesisLab_Promo_30s.mp4` |

<a id="checklist"></a>

## 上传前最终检查 / Final pre-upload checklist

- [ ] **GitHub**　推送最终源码、README、MIT 许可和提交素材。确认评委能打开仓库链接并记录提交 SHA。核对仓库中没有密钥或密码。 / Push the final source, README, MIT license and submission pack. Check judge access, record the commit SHA and ensure no signing secrets are tracked.
- [ ] **Release APK**　按 [README](../../README.md) 在 DevBox 配好全部四项正式签名变量，运行单测和 Release 构建。按 README 的 `apksigner` 命令核对发布证书指纹。不要上传调试证书签名的预览包。 / Configure all four release signing variables on the build host, run unit tests, build Release and match the signer fingerprint to the release certificate. Exclude debug-signed previews.
- [ ] **SHA-256**　确认 `dist/app-release.apk` 是本次构建产物，运行 `shasum -a 256 dist/app-release.apk`。填写文件哈希，另存证书指纹。 / Check the APK is from the final build. Record its file digest separately from the certificate fingerprint.
- [ ] **体验复测 / Smoke test**　安装最终签名包，按速测指南复测演示退出、手势、点选、雷电、彩虹及缩放。 / Install the signed APK and test demo restoration, drag, tap, lightning, rainbow and scaling.
- [ ] **30 秒视频 / 30-second video**　检查 `dist/GenesisLab_Promo_30s.mp4` 的时长、播放、声音和结尾，再上传视频或核验评委访问链接。 / Check duration, playback, sound and ending. Upload the MP4 or verify judge access to the video link.
- [ ] **平台图片 / Store artwork**　运行 `python3 tools/generate_submission_assets.py --check`。上传图标、横版封面、竖版海报和 01–05 原图，检查平台裁切与排序。 / Run the asset check, upload the icon, cover, poster and five screenshots in order, then inspect crops and ordering in the platform preview.
- [ ] **表单 / Form**　粘贴相应语言的名称、标语、简介、详述和评委指南。核对包名、版本、GitHub 链接、APK、视频和截图均对应最终提交。 / Paste the fields and judge guide for the selected language. Match the package, version, repository, APK, video and images to the final submission.
