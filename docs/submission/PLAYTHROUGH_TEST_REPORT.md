# 创世实验台 · V1.1.0 Release 全流程实测

**结论：手动主线、通关后合成与风景、无效配方、冷启动和演示隔离均通过。** 在指定模拟器上从空存档达到「创世星海」8/8，最终发现 **23/40**、风景 **2/15**、手记 **19/20**。强停冷重启与退出演示均完整恢复这些值。未观察到应用崩溃或 ANR。终章返回后仍存在一项可复现的无障碍窗口查询限制，测试脚本已自动通过公开「窗口」按钮恢复并继续断言。

[终章原始空间截图](playthrough_verified_stage7.png) · [回弹实录（V1.0 留档）](playthrough_evidence/bounce.mp4) · [动作、查询和日志证据包](playthrough_evidence/run.zip) · [复现脚本](../../tools/playthrough_test.py)

| 测试项 | 实测信息 |
| --- | --- |
| 时间 | 2026-12-20 03:30–03:39，上海时间（`tools/playthrough_test.py --clean` 一键无人值守跑通） |
| 设备 | 本机已运行的 `Pico_Emulator_6_3`，`emulator-5554`，模拟器 6.3.0，arm64-v8a，`sys.boot_completed=1` |
| 受测包 | `dist/app-release.apk`，`com.genesislab.spatial`，versionName `V1.1.0`，versionCode `3` |
| 输入 | PICO CLI 1.0.0 通过 `interact query --include-hidden` 获取当前控件，使用 `interact perform` 点图鉴卡片、场景球和 `scene.world_core_collider`。未修改存档、注入内部状态或使用演示推进主线 |
| 覆盖边界 | 真实 V1.1.0 Release 的逐步点击路径，包含同种双球、图鉴重取、结果球复用、5 种 V1.1.0 升级天气、2 项风景、无效配方拒绝音、冷启动持久化与演示隔离。未测试真机手势、拖拽手感、所有 40 个元素或全部 15 项风景 |

## 1. 包身份与清档启动

按顺序停止 `com.b612.echoes`、清空 crash 缓冲区、停止旧 Genesis 进程，执行 `pico-cli app install "$PWD/dist/app-release.apk" --replace --device emulator-5554`，安装器返回 `Success`。随后执行 `pm clear com.genesislab.spatial`，通过 `pico-cli app launch` 启动，等待稳定后发起首次查询。世界核心值和演化标题都是「初始空环」，阶段 1/8，已发现 4/40，风景 0/15，手记 0/20，台面 0/8。图鉴可取出水、火、土、风。

本地 `dist/app-release.apk` 与设备安装路径中的 `base.apk` 核对的 SHA-256 完全一致：

```text
ba342fd914aaae519be0d36c39819445dec3f41e728172e563687834d5e716ac
```

安装包在 DevBox 通过 `:app:testDebugUnitTest`（35/35 通过）与 `:app:assembleRelease` 构建，本机全程仅做模拟器安装、空间操作与视觉/音频取证。

## 2. 从初始空环到创世星海

每次点击后重新读取公开状态。取球看新增实例，选球看「已选中」，合成看两个原料实例退出、新结果球可选、最新公式、发现数和手记增量。注入看目标球消失、核心值、演化标题、阶段和风景计数。下表时间为 `events.jsonl` 中通过断言的本机时刻，阶段栏保留 UI 的 1–8 编号。

| 时间 | 场景进度与实际操作 | 注入后标题 | 阶段 | 发现 | 手记 |
| --- | --- | --- | ---: | ---: | ---: |
| 03:30:17 | 0 · 清档首启 | 初始空环 | 1/8 | 4/40 | 0 |
| 03:30:26 | 0 → 1 · 图鉴取水，选水球，注入水 | 沧海初生 | 2/8 | 4/40 | 0 |
| 03:30:51 | 1 → 2 · 水 + 土 → 泥土，泥土 + 土 → 岛屿，注入岛屿 | [岛屿升起](playthrough_evidence/stage_2.jpg) | 3/8 | 6/40 | 2 |
| 03:31:49 | 2 → 3 · 水 + 火 → 蒸汽，蒸汽 + 风 → 云，云 + 水 → 雨，注入雨 | 云雨降临 | 4/8 | 9/40 | 5 |
| 03:32:14 | 3 → 4 · 土 + 雨 → 植物，注入植物 | [草木萌发](playthrough_evidence/stage_4.jpg) | 5/8 | 10/40 | 6 |
| 03:32:42 | 4 → 5 · 植物 + 水 → 生命，注入生命 | 万物苏醒 | 6/8 | 11/40 | 7 |
| 03:33:15 | 5 → 6 · 生命 + 土 → 旅者，旅者 + 岛屿 → 村落，注入村落 | [灯火人间](playthrough_evidence/stage_6.jpg) | 7/8 | 13/40 | 9 |
| 03:33:57 | 6 → 7 · 火 + 火 → 星辰，星辰 + 星辰 → 星系，星系 + 村落 → 创世宇宙，注入创世宇宙 | [创世星海](playthrough_verified_stage7.png) | 8/8 | 16/40 | 12 |

“旅者”对应 `human`，“创世宇宙”对应 `cosmos`。同种合成使用不同实例（如星辰与从图鉴重取的第二颗星辰）。全程根据当前卡片可见性切换「全部、基础、自然、生态、生命、星海」。七次主线注入时风景均为 0/15。

**终章证据。** 第 65 次点击为世界核心注入创世宇宙。03:33:58 查询同时读到「星海终幕」、完整结语和「回到实验台」。03:34:01 保存的截图中可见满室星光、环绕升级 PBR 岛屿的星轨、村落、单光束灯塔与 Navier-Stokes 流体火焰，底部文字完整。右侧仍显示「30s 演示」。第 124 次点击才首次进入演示。

> 世界最初一无所有，直到你伸出了手。

![V1.1.0 手动主线完成时的创世星海，阶段 8/8，已发现 16/40，风景 0/15](playthrough_verified_stage7.png)

该图由 `pico-cli capture screenshot --device emulator-5554 --spatial --size 1920x1080` 原样保存。PNG 可解码，1,834,249 字节，归一化均值 0.166196、标准差 0.125721。人工复核整幅画面，无黑屏或半帧。SHA-256 为 `59229e02d8dedca375d9e8dcab8fe1054b566ba84dc988f1cd1b45a49abe7107`。终章截图拍摄早于额外 7 项发现和两次风景注入，故与最终存档计数不同。

## 3. 返回实验台与窗口查询恢复

**返回按钮通过。** 第 66 次点击直接对 AttachmentPanel 的「回到实验台」执行公开 click，`performed=true`。03:34:05 `dismiss` 事件返回 `accepted: true, closed: true`，字幕与返回按钮消失，[画面恢复白天工作台](playthrough_evidence/dismiss_settled.jpg)。未使用缩放、改存档或重启绕过终幕。

**窗口查询自动恢复。** 终章返回及部分全屋天气演出后，包级简化查询偶发只列出台面和快捷栏。脚本通过台面公开按钮「窗口」自动恢复多窗口可见性（全程 11 次），未重复注入或合成，未丢进度。对照证据见归档中的 `after_dismiss.json`、`post_finale.json`、`craft_lightning.json`。

## 4. V1.1.0 升级天气和风景

| 操作 | 合成后发现 / 手记 | 实际观察与证据 |
| --- | ---: | --- |
| 云 + 火 → 雷电 | 17 / 13 | [36 段分形蓝白主干与分支电弧在暴雨黑幕穹顶下直击台面](playthrough_evidence/weather_lightning.jpg) |
| 雨 + 风 → 风暴 | 18 / 14 | [阴沉风暴穹顶、顶云、闪电与 24° 倾斜密雨同时出现](playthrough_evidence/weather_storm.jpg)，[电弧消失后仍可见 220 道斜雨与风雾](playthrough_evidence/storm_rain.jpg) |
| 水 + 风 → 冰 | 19 / 15 | [冬季阴云天幕下前景与上方出现多景深柔和雪片，台面生成冰球](playthrough_evidence/weather_ice.jpg)。[源码](../../app/src/main/java/com/genesislab/spatial/spatial/RoomWeatherEffects.kt) 配置 `FLAKES = 172` |
| 星辰 + 火 → 太阳 | 20 / 16 | [先雾后光 6 秒体积丁达尔阳光展开金色光柱与浮雾，右侧出现太阳球](playthrough_evidence/weather_sun.jpg) |
| 云 + 太阳 → 彩虹 | 21 / 17 | [高饱和实心主虹与淡雅副虹跨过微缩岛屿](playthrough_evidence/weather_rainbow.jpg)。此时风景仍为 0/15 |
| 注入彩虹 | 21 / 17 | 03:36:11 读到风景更新及 [风景 1/15](playthrough_evidence/landscape_1.jpg)，彩虹球消失 |
| 火 + 土 → 熔岩 | 22 / 18 | 最新公式与新熔岩球 `scene.orb_lava_0048` 一致，风景仍为 1/15 |
| 岛屿 + 熔岩 → 火山 | 23 / 19 | 得到火山球 `scene.orb_volcano_0050`，风景仍为 1/15 |
| 注入火山 | 23 / 19 | 03:37:04 读到风景更新，[风景 2/15，实心彩虹与火山余烬并存](playthrough_evidence/landscape_2.jpg) |

**空间音效与雷声验证。** 音效开关为开。V1.1.0 APK 内 17 个程序化 WAV 中仅 `sfx_thunder.wav` 为 44,100 Hz、68,355 帧。进程 `28910` 的 AudioFlinger 轨道 `557` 在 `03:34:26.700` 加入、`03:34:28.355` 移除，轨道 `560` 在 `03:34:48.615` 加入、`03:34:50.267` 移除，分别对应雷电和风暴合成，帧数均精确匹配 `68,355` 且移除时剩余 `0` 帧。结合 [GenesisSceneController.kt](../../app/src/main/java/com/genesislab/spatial/spatial/GenesisSceneController.kt) 中的 `audio.playSynthesis(...)` 与 [GenesisAudioEngine.kt](../../app/src/main/java/com/genesislab/spatial/audio/GenesisAudioEngine.kt)，系统侧有完整雷声播放证据。

## 5. 无效配方与拒绝音效

- **火 + 熔岩（V1.1.0 实测）。** [操作前](playthrough_evidence/before_rejection.jpg)为 5 球，火 `scene.orb_fire_0051` 位于第 4 槽、熔岩 `scene.orb_lava_0052` 位于第 5 槽。点击两球后[显示拒绝提示](playthrough_evidence/rejection.jpg)「这两个元素暂时没有发生变化。」[稳定后](playthrough_evidence/after_rejection.jpg)两球均保持可选，全部五个实例与槽位逐一相同，手记、发现、风景均未增加。进程 `28910` 的 AudioFlinger 轨道 `585`（`03:38:05.783`–`03:38:06.029`）记录 `sfx_reject.wav` 精确 8,820 帧完整播放（移除时剩余 0 帧）。
- **水 + 泥土连续回弹录像。** 本次 `--clean` 回归未传入 `--record-bounce`，归档中保留了前序 Release 实测录制的 [回弹实录](playthrough_evidence/bounce.mp4)（1440×1438、6.494 秒、384 帧，可见双球聚拢、拒绝提示与反向弹回）。

## 6. 冷启动与演示隔离

强停前切回「全部」并取基准（`pre_restart.json`），执行 `adb -s emulator-5554 shell am force-stop com.genesislab.spatial`，确认旧进程 `28910` 消失。重新启动后等待稳定并查询（新进程 `6334`）。演示入口和出口均取自 LogWindow 底部按钮。

| 检查点 | PID | 核心与阶段 | 已发现 | 风景 | 手记 | 台面球数 |
| --- | ---: | --- | ---: | ---: | ---: | ---: |
| 强停前（`03:38:39`） | 28910 | 创世星海 8/8 | 23/40 | 2/15 | 19 | 5 |
| [冷启动恢复（`03:38:51`）](playthrough_evidence/cold_start.jpg) | 6334 | 创世星海 8/8 | 23/40 | 2/15 | 19 | 0 |
| 点击「30s 演示」后（`03:39:08`） | 6334 | 沧海初生 2/8 | 6/40 | 0/15 | 2 | 1 |
| [点击「退出演示」后（`03:39:13`）](playthrough_evidence/after_demo.jpg) | 6334 | 创世星海 8/8 | 23/40 | 2/15 | 19 | 0 |

冷启动后临时台面球清空，持久进度与彩虹、火山风景完整保留。演示中同时读到「演示模式」「演示」「退出演示」，采样时刻最新演示公式为「泥土 + 土 → 岛屿」（台面含 `scene.orb_island_0006`）。退出演示后入口恢复为「30s 演示」，最新真实公式回到「岛屿 + 熔岩 → 火山」。

冷启动（`after_restart.json`）与退出演示（`after_demo.json`）两份公开 UI 查询，排除临时 `node` 和 `operationId` 后，**31 个控件和 35 条内容完全一致**（`demo UI comparison identical: true`）。

## 7. 稳定性与 APK 审计

| 检查 | 实际结果 |
| --- | --- |
| `adb -s emulator-5554 logcat -b crash -d` | 0 行，最终保存文件 `crash.txt` 为 0 字节 |
| `adb -s emulator-5554 logcat -d \| grep -iE "FATAL EXCEPTION\|ANR in com\.genesislab"` | 0 条匹配，最终保存文件 `fatal_anr.txt` 为 0 字节 |
| 文件大小和 ZIP 完整性 | `35,630,165` 字节（约 33.98 MiB），逐项 CRC 校验通过 |
| GLB / WAV / 火焰贴图 | `42/42` 个 PBR GLB、`17/17` 个 WAV 均为 `ZIP_STORED`（压缩方法 0）；另含 2 张 Navier-Stokes 火焰帧序列贴图 PNG |
| Compose Material | `classes.dex`、`classes2.dex`、`classes3.dex`、`AndroidManifest.xml` 分别 **0 命中**（覆盖 ASCII 与 UTF-16LE 的 `androidx.compose.material*` / Material3） |
| 单元测试（DevBox） | `./gradlew :app:testDebugUnitTest` **35/35 通过** |

## 8. 复现与证据索引

在项目根目录运行，需要已启动并授权的 `emulator-5554`、PICO CLI、ADB、Python 3.9+ 及 ImageMagick 7 的 `magick`。**以下命令会重新安装 Release、清空本应用存档和设备 crash 缓冲区，并停止 `com.b612.echoes`。**

```bash
python3 tools/playthrough_test.py --clean --out "dist/qa-$(date +%Y%m%d-%H%M%S)"
```

[run.zip](playthrough_evidence/run.zip) 包含本次 V1.1.0 Release 全流程的 48 份 JSON / JSONL / 日志文件：

- `install.json`、`info.json`、`initial.json` 保留安装包信息、版本（`V1.1.0`）与清档首启状态。
- `actions.jsonl` 顺序记录全部 **125 次**公开操作，125/125 返回 `performed=true` 且 `operationId` 唯一：33 次图鉴取球、49 次场景球点击、9 次世界核心点击、20 次分类切换、11 次窗口恢复、1 次终章返回和 2 次演示开关。
- `events.jsonl`（75 条事件）记录每个关键检查点时刻、包审计、AudioFlinger 轨道、冷启动 PID 切换及日志归零结果；另附 `craft_*.json`、`inject_*.json`、`finale.json`、`lightning_tracks.json`、`storm_tracks.json`、`reject_tracks.json`、`crash.txt`、`fatal_anr.txt`。
- `pre_restart.json`、`after_restart.json`、`in_demo.json`、`after_demo.json` 用于复核冷启动持久化与演示隔离。附图 JPEG 均为本次 1920×1080 空间截图原图等尺寸转码，[playthrough_verified_stage7.png](playthrough_verified_stage7.png) 保留原始 PNG。
