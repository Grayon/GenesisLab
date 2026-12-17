# 创世实验台 · Release 全流程实测

**结论：手动主线、通关后合成与风景、无效配方、冷启动和演示隔离均通过。** 在指定模拟器上从空存档达到「创世星海」8/8，最终发现 **23/40**、风景 **2/15**、手记 **19/20**。两次强停重启均恢复这些值。未观察到应用崩溃或 ANR。终章返回后有一项可复现的无障碍窗口查询限制，见下文。

[终章原始空间截图](playthrough_verified_stage7.png) · [回弹实录](playthrough_evidence/bounce.mp4) · [动作、查询和日志证据包](playthrough_evidence/run.zip) · [复现脚本](../../tools/playthrough_test.py)

| 测试项 | 实测信息 |
| --- | --- |
| 时间 | 2026-12-17 23:08–23:22，上海时间。包含检查证据与完善脚本的停顿，不能用作通关耗时基准 |
| 设备 | 本机已运行的 `Pico_Emulator_6_3`，`emulator-5554`，模拟器 6.3.0，arm64-v8a，`sys.boot_completed=1` |
| 受测包 | `dist/app-release.apk`，`com.genesislab.spatial`，versionName 1.0，versionCode 1 |
| 输入 | PICO CLI 1.0.0 通过 `interact query --include-hidden` 获取当前控件，使用 `interact perform` 点图鉴卡片、场景球和 `scene.world_core_collider`。未修改存档、注入内部状态或使用演示推进主线 |
| 覆盖边界 | 真实 Release 的逐步点击路径，包含同种双球、图鉴重取和结果球复用。未测试真机手势、拖拽手感、所有 40 个元素或全部 15 项风景 |

## 1. 包身份与清档启动

按顺序停止无关的测试应用、清空 crash 缓冲区、停止旧 Genesis 进程，执行 `pico-cli app install "$PWD/dist/app-release.apk" --replace --device emulator-5554`。安装器返回 `Success`。随后执行 `pm clear com.genesislab.spatial`，返回 `Success`。通过 `pico-cli app launch` 启动，等待 3.5 秒后发起首次查询。世界核心值和演化标题都是「初始空环」，阶段 1/8，已发现 4/40，风景 0/15，手记 0/20，台面 0/8。图鉴可取出水、火、土、风。

本地 APK 与设备安装路径中的 `base.apk` 在游玩期间和最后复核时的 SHA-256 相同。

```text
91d6d81e9c20ad445f482c3137b09cd8f75feda391bc31d5dcd63b57f5b4d37a
```

环境检查提示本机缺完整 Android SDK，性能工具依赖及项目的 CLI 忽略规则也有警告。模拟器状态保有 Vulkan/MoltenVK 启动警告。ADB、安装、启动、场景操作和图像解码均在本次实测中可用。未做本地构建、工具升级或工程配置变更。

## 2. 从初始空环到创世星海

每次点击后重新读取公开状态。取球看新增实例，选球看「已选中」，合成看两个原料实例退出、新结果球可选、最新公式、发现数和手记增量。注入看目标球消失、核心值、演化标题、阶段和风景计数。下表的时间是通过断言的本机时刻，阶段栏保留 UI 的 1–8 编号。

| 时间 | 场景进度与实际操作 | 注入后标题 | 阶段 | 发现 | 手记 |
| --- | --- | --- | ---: | ---: | ---: |
| 23:08:17 | 0 · 清档首启 | 初始空环 | 1/8 | 4/40 | 0 |
| 23:10:02 | 0 → 1 · 图鉴取水，选水球，注入水 | 沧海初生 | 2/8 | 4/40 | 0 |
| 23:10:42 | 1 → 2 · 水 + 土 → 泥土，泥土 + 土 → 岛屿，注入岛屿 | [岛屿升起](playthrough_evidence/stage_2.jpg) | 3/8 | 6/40 | 2 |
| 23:11:09 | 2 → 3 · 水 + 火 → 蒸汽，蒸汽 + 风 → 云，云 + 水 → 雨，注入雨 | 云雨降临 | 4/8 | 9/40 | 5 |
| 23:11:24 | 3 → 4 · 土 + 雨 → 植物，注入植物 | [草木萌发](playthrough_evidence/stage_4.jpg) | 5/8 | 10/40 | 6 |
| 23:11:42 | 4 → 5 · 植物 + 水 → 生命，注入生命 | 万物苏醒 | 6/8 | 11/40 | 7 |
| 23:12:07 | 5 → 6 · 生命 + 土 → 旅者，旅者 + 岛屿 → 村落，注入村落 | [灯火人间](playthrough_evidence/stage_6.jpg) | 7/8 | 13/40 | 9 |
| 23:12:38 | 6 → 7 · 火 + 火 → 星辰，星辰 + 星辰 → 星系，星系 + 村落 → 创世宇宙，注入创世宇宙 | [创世星海](playthrough_verified_stage7.png) | 8/8 | 16/40 | 12 |

“旅者”对应 `human`，“创世宇宙”对应 `cosmos`。同种合成确实使用不同实例，例如星辰 `0027` 与从图鉴再次取出的 `0028`。全程根据当前卡片可见性切换「全部、基础、自然、生态、生命、星海」。七次主线注入时风景均为 0/15。

**终章证据。** 第 65 次点击为世界核心注入创世宇宙。23:12:39 查询同时读到「星海终幕」、完整结语和「回到实验台」。23:12:42 保存的截图中可见满室星光、环绕岛屿的轨道、村落和灯塔，底部文字完整。右侧仍显示「30s 演示」。第 124 次点击才首次进入演示。

> 世界最初一无所有，直到你伸出了手。

![手动主线完成时的创世星海，阶段 8/8，已发现 16/40，风景 0/15](playthrough_verified_stage7.png)

该图由 `pico-cli capture screenshot --device emulator-5554 --spatial --size 1920x1080` 原样保存。PNG 可解码，1,788,915 字节，归一化均值 0.168732、标准差 0.132997。人工复核整幅画面，无黑屏或半帧。SHA-256 为 `d17491dc26dd833b7e5e58c12c2e92ff673a03799228a4cdbed7a112a538e7df`。终章截图拍摄早于额外 7 项发现和两次风景注入，故与最终存档计数不同。

## 3. 返回实验台与窗口查询限制

**返回按钮通过。** 第 66 次点击直接对 AttachmentPanel 的「回到实验台」执行公开 click，`performed=true`。随后查询读到「已回到实验台。」，字幕与返回按钮消失，[画面恢复白天工作台](playthrough_evidence/dismiss_settled.jpg)。未使用缩放、改存档或重启绕过终幕。

**可复现的自动化限制。** 返回后部分包级查询只列出台面和快捷栏。截图仍能看到图鉴、演化图、手记，简化查询中却没有「已发现」。第一次返回后及第一次雷电合成后，测试脚本读取该字段时各中断一次，Python 报 `ValueError: '已发现' is not in list`。当时应用仍在运行，之前的点击已经生效。一次诊断查询指定 `--limit 250` 也被 CLI 拒绝，允许范围为 1–100。

通过台面公开按钮「窗口」恢复多窗口查询，再读取已完成动作的结果。全程使用了 11 次「窗口」，未重复注入或合成，未丢进度。复现脚本已加入该处理。对照证据包括归档中的 `after_dismiss.json`、`after_lightning.json`、`post_finale.json` 和 `craft_lightning.json`。目前无法凭这些现象确定问题属于 ROM 查询、焦点管理还是应用的语义发布。

## 4. 天气和风景

| 操作 | 合成后发现 / 手记 | 实际观察与证据 |
| --- | ---: | --- |
| 云 + 火 → 雷电 | 17 / 13 | [蓝白分叉电弧由视野上缘落到台面，伴随冲击环](playthrough_evidence/weather_lightning.jpg) |
| 雨 + 风 → 风暴 | 18 / 14 | [闪电与斜雨同时出现](playthrough_evidence/weather_storm.jpg)，[电弧消失后仍可见跨房间的风带和雨线](playthrough_evidence/storm_rain.jpg) |
| 水 + 风 → 冰 | 19 / 15 | [房间前景和上方出现蓝白晶片，台面生成冰球](playthrough_evidence/weather_ice.jpg)。[源码](../../app/src/main/java/com/genesislab/spatial/spatial/RoomWeatherEffects.kt) 配置 `FLAKES = 48` 并按此创建数组。单视角无法独立核清全部 48 片 |
| 星辰 + 火 → 太阳 | 20 / 16 | [墙面可见从上方向两侧展开的浅金色光束和金色微粒，右侧出现太阳球](playthrough_evidence/weather_sun.jpg)。浅墙上的光束对比较低 |
| 云 + 太阳 → 彩虹 | 21 / 17 | [多色弧带两端落在微缩岛屿两侧](playthrough_evidence/weather_rainbow.jpg)，顶部有一段被演化窗口遮挡。此时风景仍为 0/15 |
| 注入彩虹 | 21 / 17 | 23:15:55 读到「彩虹为微缩世界增添了新的风景。」及 [风景 1/15](playthrough_evidence/landscape_1.jpg)，彩虹球消失 |
| 火 + 土 → 熔岩 | 22 / 18 | 最新公式与新熔岩球 `scene.orb_lava_0048` 一致，风景仍为 1/15 |
| 岛屿 + 熔岩 → 火山 | 23 / 19 | 得到火山球 `scene.orb_volcano_0050`，风景仍为 1/15 |
| 注入火山 | 23 / 19 | 23:16:28 读到「火山为微缩世界增添了新的风景。」和「已点亮『火山余烬』」。[风景 2/15，彩虹与山体橙红熔岩共存](playthrough_evidence/landscape_2.jpg) |

**雷声音频。** 音效开关为开。APK 中 9 个 WAV 仅 `sfx_thunder.wav` 为 44,100 Hz、68,355 帧。进程 16402 的 AudioFlinger 轨道 370 在 23:13:57.472 加入、23:13:59.130 移除，轨道 373 在 23:14:55.039 加入、23:14:56.705 移除。两段分别对应雷电和风暴，帧数均匹配且移除时剩余 0 帧。结合[合成的音效调用](../../app/src/main/java/com/genesislab/spatial/spatial/GenesisSceneController.kt)，系统侧有雷声播放证据。未监听物理扬声器，不能由此判断听感或响度。回弹录像无音轨。

## 5. 无效配方和回弹

- **火 + 熔岩。** [操作前](playthrough_evidence/before_rejection.jpg)为 5 球，火 `scene.orb_fire_0051` 位于第 4 槽、熔岩 `scene.orb_lava_0052` 位于第 5 槽。点击两球后[显示拒绝提示](playthrough_evidence/rejection.jpg)「这两个元素暂时没有发生变化。」[稳定后](playthrough_evidence/after_rejection.jpg)两球均可选，全部五个实例和槽位逐一相同，手记、发现、风景均未增加。AudioFlinger 另有 8,820 帧的拒绝音记录。
- **水 + 泥土。** 演示隔离测试结束后，在空台面独立补测。[原始连续录像](playthrough_evidence/bounce.mp4)为 1440×1438、6.494 秒、384 帧。约 4.5–5.3 秒可见两球离开原槽、聚拢，提示由「正在合成…」切换为拒绝文本，两球向相反方向弹回。查询仍有 `water_0007` 和 `mud_0008` 两个可选实例。第二次冷启动前仍为 19 条手记。

## 6. 冷启动与演示隔离

首次强停前切回「全部」并取基准，执行 `adb -s emulator-5554 shell am force-stop com.genesislab.spatial`，确认旧进程消失。重新启动后等待 3.5 秒再查询。演示入口和出口均取自「手记、神谕、控制」所在 LogWindow 底部的按钮，未误点同名 Dock 按钮。

| 检查点 | PID | 核心与阶段 | 已发现 | 风景 | 手记 | 台面球数 |
| --- | ---: | --- | ---: | ---: | ---: | ---: |
| 首次强停前 | 16402 | 创世星海 8/8 | 23/40 | 2/15 | 19 | 5 |
| [首次冷启动](playthrough_evidence/cold_start.jpg) | 24150 | 创世星海 8/8 | 23/40 | 2/15 | 19 | 0 |
| 点击「30s 演示」等待 3 秒后查询 | 24150 | 沧海初生 2/8 | 5/40 | 0/15 | 1 | 2 |
| [点击「退出演示」等待 2 秒后查询](playthrough_evidence/after_demo.jpg) | 24150 | 创世星海 8/8 | 23/40 | 2/15 | 19 | 0 |
| 补测回弹后再次强停、冷启动 | 26454 | 创世星海 8/8 | 23/40 | 2/15 | 19 | 0 |

初次重启后有「进度已恢复，已发现的元素可从图鉴取回。」提示。临时台面球清空，持久进度与彩虹、火山风景保留。演示中同时读到「演示模式」「演示」「退出演示」，当时最新公式为水 + 土 → 泥土。退出后入口恢复为「30s 演示」，最新真实公式回到岛屿 + 熔岩 → 火山。

首次冷启动、退出演示、第二次冷启动的三份查询，排除临时 `node` 和 `operationId` 后，**31 个控件和 35 条内容完全一致**。这是对公开进度、可见历史和实际重载结果的验证。未读取私有存档字节，未让演示自然播放满 30 秒。

## 7. 稳定性与 APK 审计

| 检查 | 实际结果 |
| --- | --- |
| `adb -s emulator-5554 logcat -b crash -d` | 0 行，最终保存文件 0 字节 |
| `adb -s emulator-5554 logcat -d \| grep -iE "FATAL EXCEPTION\|ANR in com\.genesislab"` | 0 条匹配。中途、演示退出后及补测后均检查，最后再次直接运行该管道复核 |
| 文件大小和 ZIP 完整性 | 31,242,202 字节，约 29.79 MiB，逐项 CRC 校验通过 |
| GLB / WAV | 42/42 个 GLB、9/9 个 WAV 都为 ZIP Stored，压缩方法 0 |
| Compose Material | `classes.dex`、`classes2.dex`、`classes3.dex`、`AndroidManifest.xml` 分别 0 命中。检查点分和斜杠形式的 `androidx.compose.material` 前缀，覆盖 ASCII 与 UTF-16LE，也包括 Material3 |

结果限于此次运行与可读取的日志缓冲区。未发现需要停止测试的 P0 崩溃，无应用异常栈可附。包内字符串审计不能替代依赖图分析。

## 8. 复现与证据索引

在项目根目录运行，需要已启动并授权的指定模拟器、PICO CLI、ADB、Python 3.9+ 及 ImageMagick 7 的 `magick`。**以下命令会重新安装 Release、清空本应用存档和设备 crash 缓冲区。** 输出目录必须是新目录。省略 `--out` 时使用独立的临时目录，不覆盖本报告的证据。

```bash
python3 tools/playthrough_test.py --clean --record-bounce --out "dist/qa-$(date +%Y%m%d-%H%M%S)"
```

本次先用命令行执行安装、首查及首次取水，再分段调用同一脚本的操作和断言。读取窗口失败时从当前状态继续，未重置进度。最终脚本整合了前置命令、窗口恢复、日志检查和可选补录。未为了重跑整合版再次清除已验证的存档。合成公式和阶段断言已用本次留存的查询重新核对。录制参数为可选项，去掉 `--record-bounce` 仍执行火 + 熔岩负例、首次冷启动和演示隔离。复跑需检查实际截图和音频轨道，瞬时特效可能受采样时机影响。

[run.zip](playthrough_evidence/run.zip) 中可按以下顺序复查数据。

- `install.json`、`info.json`、`launch.json`、`initial.json`、`pre_water.json`、`water.json`、`spawned.json` 保留安装和首个取球过程。
- `actions.jsonl` 按顺序合并首次取水与后续 128 次操作。129 次均返回 `performed=true` 且操作 ID 唯一。35 次图鉴取球、51 次场景球点击、9 次世界核心点击、20 次分类切换、11 次窗口恢复、1 次返回和 2 次演示操作。完成判断另见 `craft_*.json`、`inject_*.json`、`finale.json` 等查询。
- `events.jsonl` 记录检查时刻，状态数组依次为核心标题、阶段序号、已发现数、风景数、手记条数。另附 `*_tracks.json`、`recording.json`、`crash.txt`、`fatal_anr.txt`。
- `pre_restart.json`、`after_restart.json`、`in_demo.json`、`after_demo.json`、`disk_after_demo.json` 可用于复核隔离和持久化。附图 JPEG 为实测 1920×1080 空间截图的等尺寸转码。终章 PNG 与回弹 MP4 保留原文件，`hashes.txt` 记录 APK、视频和原始 PNG 的 SHA-256。

本次未改动 Kotlin、Gradle 或应用资源，未执行 Git 提交。测试结束时保留用户原先运行的模拟器，Genesis Lab 位于已恢复的「创世星海」实验台。
