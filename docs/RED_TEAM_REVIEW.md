# Genesis Lab 创世实验台 · 参赛前红队评审

**裁决　REWORK ｜立即启动 M1，暂缓提交当前版本。**

评审基线为 2026-12-17 北京时间，早期工程快照和 [DESIGN.md](DESIGN.md)。按 [赛事规则第 1 页](https://spaceprogram-cn.picoxr.com/docs/pico-space-program-rules.pdf#page=1)倒排，截止 **12 月 19 日 09:00**。以下以 12 月 17 日 13:00 为 H0，前 20 小时必须有可玩、可录屏的版本。

[窗口](#q1) · [星空](#q2) · [资产与打包](#q3) · [手势](#q4) · [双模式与录屏](#q5) · [工期与验收](#q6) · [评分红线](#q7) · [配方与状态](#data) · [Decision Lock](#lock) · [核验记录](#evidence)

**最值得保的画面**是玩家把刚合出的岛屿放进海面，岛从水下升起，图鉴、手记、图谱同时给出因果反馈。开场只教“点水，再点土”，第二步直接提示“泥土再加土”。首分钟让人亲自完成一次改变世界的操作。星海给这条路径收尾。先删掉不能让评委更快理解这件事的功能。

## 一、先处理这五项

| 顺序 | 风险与证据 | 失败场景 | 最小修正和关闭条件 |
|---|---|---|---|
| 1 · P0 | **目前只有启动壳**。`Main.kt:8–14` 只调 `HomeStage`，[实际函数](../app/src/main/java/com/genesislab/spatial/content/HomeStage.kt#L25)为空，现有模拟器原应用只见房间。`assets` 只有 `box.usdz`。 | 安装成功，评委无法完成任何合成，触犯核心流程准入条件。 | H6 可见三窗、四球、台座，H11 鼠标完成海岛，H20 从冷启手玩到终幕并能重进。禁止用自动演示代替手玩验收。 |
| 2 · P0 | **交付链还没成立**。`git remote` 无输出，设计未跟踪，根目录无 README、LICENSE。`build.gradle.kts:22–30` 没有项目内 Release 签名配置。尚无候选包 30 分钟证据。 | 只有本地 APK 或视频，评审服务无法取对应提交，或最后发现重启丢档，无时间复测。 | H0 并行准备 GitHub 访问、素材和签名路径。H34 前用同一已测包、提交号与必需素材完成首次有效提交。留足重新验证时间。见 [规则第 4–5 页](https://spaceprogram-cn.picoxr.com/docs/pico-space-program-rules.pdf#page=4)。 |
| 3 · P0 | **原配方与剧本不闭合**。[设计 L92–111](DESIGN.md#L92) 给出 40 个 ID、9 条例子，按例子仅达 6/40。基础水土已解锁，按发现驱动会跳关。`star`、`galaxy`、`cosmos` 都能收尾的写法互相冲突。 | 水土只得泥，云雨无来源，提前播完星空，提示找不到下一步。 | 采用[已验证候选表](review/recipes.candidate.json)。允许复制已发现元素、区分物体实例，用显式注入推进七次，仅 `cosmos` 收尾。M1 移植 JVM 验证。 |
| 4 · P0 | **把启动和结局押在设备能力或未证实 API 上**。Manifest L28–57 实际为 Mixed 且三个沉浸值均为 100。未声明空间数据权限。公开管理器无动态写入方法。 | 直接改 style 为 2 会锁到完全沉浸，缺背景时黑屏。启动等桌面、结局等双手会卡住单鼠标路径。 | 保留 Mixed，默认桌立即呈现，鼠标可完成所有命令，ECS 控制可撤销星幕。拒权、无平面、损坏模型、无双手各跑全程。 |
| 5 · P1，项目合规必修 | **构建产物违背仓库约束，窗口与资源风险被推迟**。[构建文件 L52、58](../app/build.gradle.kts#L52) 引入工具链依赖且没有 `noCompress`。原 APK 的 USDZ 已压缩，Release 也引入 Compose Material。设计要到 M4 才合窗。 | 后期导入素材才发现打包问题。窗口把手挡岛。重进不断新开窗口或泄漏资源。压缩本身尚无必崩证据。 | M1 删除两条未用工具依赖、补资源配置，双变体复查。M2 提前验证真实窗口，M4 起反复关窗重进并核对资源。 |

**证据如何读**　“模拟器实测”指独立测试包在 PICO Emulator 6.3.0 的实际输出。“编译通过”指针对 BOM 6.3.4 的 DevBox Kotlin 检查。“文档”指匹配的 6.3 公开资料。产品规则、坐标、时间和性能阈值属于本次建议。所有未覆盖的设备效果均为**待编译期或真机核验**。主工程没有获得测试包里的功能。

## 二、逐项回答 DESIGN 第 7 节

<a id="q1"></a>
### Q1　DefaultStage 与三个真正独立的平面窗

**锁定一个 DefaultStage 和三个同级 WindowContainer。** 保持 [SpatialApplication.kt](../app/src/main/java/com/genesislab/spatial/platform/SpatialApplication.kt) 的 `launch(::mainApp)` 和 [LaunchActivity.kt](../app/src/main/java/com/genesislab/spatial/platform/LaunchActivity.kt) 的 `SpatialLaunchActivity`。在 [Main.kt](../app/src/main/java/com/genesislab/spatial/Main.kt) 同一个 `SpatialAppScope` 注册四个容器。只用一个默认入口。每个内容根单独套 `PicoTheme`，在组合中取得 `LocalSpatialNavigator.current`。调用 `openWindowContainer`，未证实的 `openWindow` 不进入工程。[注册窗口](https://developer.picoxr.com/document/spatial-sdk/register-window-containers/) · [窗口导航](https://developer.picoxr.com/document/spatial-sdk/open-or-close-window-containers/)

**模拟器实测，以下为隔离代码节选。** `Desk`、`Title` 是探针函数，完整导入、两侧定位与注销路径见[可复现实验](review/SDK_PROBE.md)。

```kotlin
fun windows(scope: SpatialAppScope) = with(scope) {
    DefaultStage { PicoTheme { Desk() } }
    WindowContainer(id = "graph", form = Form.Planar,
        defaultSize = WindowContainerSize(480.dp, 180.dp)) {
        PicoTheme {
            val nav = LocalSpatialNavigator.current
            Title("演化图谱")
            LaunchedEffect(Unit) {
                nav.openWindowContainer("codex", tag = "main")
                nav.openWindowContainer("log", tag = "main")
            }
        }
    }
    WindowContainer(id = "codex", form = Form.Planar,
        defaultSize = WindowContainerSize(352.dp, 360.dp), placement = {
            containers.firstOrNull { it.id == "graph" && it.tag == "main" }
                ?.let { Placement.left(it, 32.dp) } ?: Placement.none()
        }) { PicoTheme { Title("元素图鉴") } }
    // log 同尺寸，改用 Placement.right(it, 32.dp)
}
```

在 `Desk` 中先取 `val nav = LocalSpatialNavigator.current`，用 `LaunchedEffect(Unit) { nav.openWindowContainer("graph", tag = "main") }` 打开中心锚窗。等它的内容进入组合再开两翼。`tag = null` 每次新建，固定 id/tag 复用。`nav.closeWindowContainer("graph", tag = "main")` 关闭指定实例。**生产版增加会话级“首次已打开”标志**，避免重组、重进或图谱重建擅自恢复用户刚关闭的窗口。Dock 提供分窗重开。锚窗缺失时先恢复它再开侧窗，`Placement.none()` 只作为兜底。复用不保证重排或恢复默认位置。

| 组件 | 在本作中的职责 | 限制 |
|---|---|---|
| `WindowContainer` | 左窗点已发现元素生成实体，右窗看历史、提示、演示，中上窗显示八段演化、当前目标和最近一条因果链。 | `Placement.left/right/top` 的参照物是已存在的容器代理。`Placement.top(it)` 已编译。本次把图谱放在台座上方、两翼之间，三窗中心近似同高，不承诺图谱同时高于两翼。 |
| `Subwindow` | 可作为某个平面宿主的附属详情。此次不用。 | 依赖宿主和附着关系，不承担 Stage 下的独立业务窗。 |
| `SpatialView` + `AttachmentPanel` | Stage 内一个 3D 视图，固定 Dock、选中提示或返回键。`panelSize(192.dp, 76.dp)` 在组合中计算，用 `AttachmentPanel("dock", size = dockSize)` 声明，`initial` 中通过 `panels.entity("dock")` 取实体，设置变换、加入父节点。 | 属于场景内容，不计为独立窗口。不要为每颗球开活动窗口、嵌套另一层 SpatialView 或让不可见面板截获输入。 |

[设计 L37–58](DESIGN.md#L37) 的 ±0.68 m 若与台面同深度 0.82 m，仅左右中心就张开约 `2 × atan(0.68/0.82) = 79.3°`，超过自定水平 65°。内倾 18° 改善朝向，无法缩小中心夹角。窗口由系统定位，不应把米制绝对位置写成 DSL 承诺。

![独立包验证图，左图鉴、中图谱、右手记，下方晶体、四球和 Dock，背景为星幕](review/layout.png)

**第三轮原图仅证明可行性。** 日志两翼均为 `anchor=true`，系统同时出现三个 `SpatialStubActivity`。第一轮台面过低，第二轮图谱把手压住晶体。第三轮默认视角中，测试晶体中心 `(0, 1.355, -1.52) m`，四球 `x = (i−1.5)×0.14`、`y = 1.232`、`z = −1.46`，Dock 中心 `(0, 1.138, -1.46) m`。2160×2158 原图居中 16:9 约在 y=472–1686，Dock 下缘约 1658，余量仅 28 px。**这组数仅用于模拟器复测**，晶体不是直径 0.60 m 的成品岛。正式录制把画面中心略下移，真实 UI、树顶、手柄、字幕四周各留约 5%。必要时缩小岛的可视子树，保留足够大的命中体。屏幕小则折叠图谱到单行，最差保留两扇独立窗并把图谱并入手记，保留 Dock。验收需冷启、重启、单独关闭恢复各三次，全程无需手动移窗。

<a id="q2"></a>
### Q2　星空由 Mixed 中的场景内容控制

[Manifest L28–57](../app/src/main/AndroidManifest.xml#L28) 在启动 Activity 上配置 `pico.spatial.stage.style=1`，即 `StageStyle.Mixed`。目前 `immersion / immersion_min / immersion_max = 100 / 100 / 100` 仅 Progressive 生效。**只改 style 到 2 是高危变更**。建议将 `YourStage` 改成稳定的 `genesis_lab` 并同步引用，保留 style 1，按本地 `containers/stage.md` 将 Mixed 三项统一成 0/0/0，或删掉无效的 Progressive 三项。隔离实测沿用了模板 100/100/100，改元数据后仍需冷启复核。

| 选择 | 能力与代价 | 裁决 |
|---|---|---|
| Mixed + 内视星幕 | 保留透视和系统环境光。应用能准时改变虚拟穹顶透明度，房间可能仍隐约可见，近距离走动会有视差，透明大面有填充成本。 | **采用**。不要宣称系统已关闭透视。 |
| Progressive | 系统允许用户在预设范围调整真实与虚拟内容比例。0 可能看不到虚拟内容，100 看不到房间，中间值环境光混合。用户设置会影响演出时刻与实际亮度。 | 延期。仅在需要用户自主调沉浸且已准备完整背景时启用。 |
| Full 或重开 Stage | 可完全替换背景，需要虚拟环境、光照与退出恢复。活动期间不能改变 Stage 样式。 | 砍掉，避免切换导致窗口、订阅和物体状态重建。 |

**已核实的边界。** `com.pico.spatial.ui.platform.containers.StageStyle.Progressive` 是枚举项。显式 `Stage(id = "other_stage", immersion = Immersion(min = 0, max = 100, default = 50)) { … }` 可编译，默认 Stage 走 Manifest。`LocalStageImmersionManager.current.currentImmersionLevel.intValue` 可在组合中读取。公开 `StageImmersionManager` 列出 `IntState`、最小最大值、`addImmersionListener`、`removeImmersionListener`。未找到公开运行时写入沉浸度的 setter。该设想**待编译期或真机核验**，不依赖猜测的方法、反射或反复 `openStage`。[Stage 声明](https://developer.picoxr.com/document/spatial-sdk/register-stages/) · [Stage 打开与关闭](https://developer.picoxr.com/document/spatial-sdk/open-or-close-stages/)

**模拟器实测的穹顶与 ECS 更新核心**，省略资源登记，完整的无参 `LabSystem : com.pico.spatial.core.ecs.System()` 在[附件](review/SDK_PROBE.md)。

```kotlin
@MainThread
fun dome(): Entity {
    val mat = UnlitMaterial.create().apply {
        setBaseColor(Color4(0.008f, 0.025f, 0.16f, 1f))
        setCullingMode(MaterialCullingMode.FRONT)
        setBlendingMode(BlendingMode.TRANSPARENT)
    }
    return ModelEntity(MeshResource.createSphere(2.3f), mat).apply {
        components.set(OpacityControllerComponent(0f))
    }
}
// System.update(context: SceneUpdateContext) 内，c 仅属于星幕
// c.opacity = (c.opacity + context.deltaTime * 0.9f).coerceAtMost(0.92f)
```

- 外朝三角形从内部看，剔除正面。2.3 m 是固定机位试验值，星点在约 2.16 m，位于壳内。两者都不加碰撞体。隔离包观测到 `fade ready 0.92` 且透视轮廓仍可见。正式版只对独立星空节点渐显，星点与壳同步，台座和返回控制保持可见。离开终幕反向淡出。取消演示、前后台切换时恢复一致状态。移动导致穿出球体时关闭穹顶或扩大范围再测。
- **可见背景与环境光分开验收**。本地官方沉浸教程 `stage-3` L59–60 提醒 Full 或 Progressive=100 若无场景或天空球，背景会黑。IBL 主要影响受光物体及反射。`StageEnvironmentLightingComponent(ImageBasedLightSource.Single(t), 0f)` 已编译，`t` 是合适的 `TextureResource`，第二项是强度指数。它不能单独画出天空。官方 `image-based-lighting` 说明 Mixed 下该组件不生效，系统优先使用现实 IBL。勿把泛化的“必须上 Skybox”警告理解成 Mixed 也必须加载 HDR。未验证任何单独的 `Skybox` 构造器。
- **保底路径**　GLB 未就绪就保留透视，播放本地几何星环和字幕，绝不先压黑背景再等 IO。M5 首次实测故意缺失一份星空资产，仍能看到台面、返回并再次合成。若出现透明排序、眩晕或帧时间压力，先关全屏幕壳，保留星点和轨道。

<a id="q3"></a>
### Q3　首选共享原生几何，加少量 Python 生成的静态 GLB

| 方案 | 已核验的优势 | 风险及决策 |
|---|---|---|
| `MeshResource` + `ModelEntity` | 球体和材质在模拟器可见，碰撞组件创建成功，不依赖文件解析。适合底座、球、星环替代物。 | 若为每片叶、每颗星创建实体，遍历、提交和分配照样过高。共享网格、形状和只读材质，每个可动实例独立 Transform。**P0 永久兜底**。 |
| Python → GLB 2.0 | 实测一颗有 `NORMAL`、`COLOR_0` 和 PBR 的双色晶体，以及一个含 840 颗星的双面无光照三角网格，二者都显示。 | 只做环台、岛、树群、村落、星场等高识别度静态块。不要把复杂扩展、导入灯光、点线原语或嵌入动画当保底。材质或顶点色异常时退到分材质不透明块或原生着色模型。 |
| Python → USDZ | SDK 有 USD 工作流，可用 `UsdPreviewSurface`、`primvars:displayColor` 和 `displayOpacity`，适合已有 USD 生产链。 | 当前仅有模板 USDZ，未跑自制 USDZ 显示。需要验证 USD 打包对齐、纹理相对路径、坐标、材质和工具环境。**本轮不新建第二条管线**。普通 ZIP 改后缀不可作为发布流程。 |

**导出契约**　单位米，右手系 +Y 向上，默认视线朝 −Z，统一应用缩放。USD 显式 `metersPerUnit=1`、`upAxis=Y`。球的枢轴放中心，岛和建筑放底面中心，旋转件放转轴。每次输出记录 AABB、三角面数、材质数、枢轴及源脚本版本。检查非退化三角形、绕序、归一法线、硬边分顶点、有限值与索引范围。用纹理才要求对应 UV，优先 UV0，切线空间法线贴图要有匹配切线。GLB 用内嵌 buffer，4 字节对齐，`POSITION` 提供 min/max，顶点颜色用线性浮点 VEC3/4，白色 `baseColorFactor`、金属度 0、粗糙度约 0.8，避免颜色被重复相乘。先测一米参照和背面剔除，再批量生产。[两份实际生成代码](review/SDK_PROBE.md)

**加载与层级。** `Entity.loadSuspend("asset://models/test.glb")` 在 `SpatialView(initial = …)` 内已跑通。先把可玩的原生根挂到内容，再异步添加装饰。`initial` 按视图实例执行，重建仍会再进。以下为加载方式节选。

```kotlin
SpatialView(modifier = Modifier.fillMaxSize(), initial = { content, _ ->
    val group = Entity()
    content.addEntity(group)
    val model = Entity.loadSuspend("asset://models/test.glb")
    group.addChild(model)
})
```

生产代码须登记根、保留取消异常、捕获单个资产失败。挂起恢复时检查场景代数与根身份，已退出则销毁迟到实体。模型根可能只有 Transform，实际 `ModelComponent` 在子节点。将视觉子树放进应用自有的元素根，把碰撞和选择代理放在稳定根。子节点命中映射回同一实例。不要依赖导入节点名或顶点颜色自动生成交互。网格和材质缓存按场景持有，不共享可变的临时高亮材质。

**M1 第一笔构建修正。** [版本目录](../gradle/libs.versions.toml) 和 [app Gradle](../app/build.gradle.kts) 保留 BOM、PICO 模块与现有替换排除规则。删除 `implementation(libs.androidx.ui.tooling)` 和没有使用的 `debugImplementation(libs.androidx.ui.tooling.preview)`。在既有 `android` 块加入下列内容。

```kotlin
androidResources {
    noCompress += listOf("usdz", "glb", "gltf", "bundle", "wav", "ogg")
}
```

原包 `assets/box.usdz` 为 `Defl:N`，217200 B 压成 168256 B。DevBox 解析原 Release 路径为 `ui-tooling → ui-tooling-android:1.10.4 → androidx.compose.material:material:1.0.0 → material-icons-core / material-ripple`。未发现 Material3。隔离副本移除后 Debug 和 Release 运行时依赖中均未再发现 Compose Material，USDZ 和两个 GLB 都是 `Stored`。这一步消除的是已证实的项目违规。没有实证表明原模板会因它崩溃。

```bash
bash scripts/build-devbox.sh :app:testDebugUnitTest
bash scripts/build-devbox.sh :app:assembleDebug
bash scripts/build-devbox.sh ':app:dependencies --configuration debugRuntimeClasspath'
bash scripts/build-devbox.sh ':app:dependencies --configuration releaseRuntimeClasspath'
unzip -lv dist/app-debug.apk | grep -E 'assets/.*\.(usdz|glb|gltf|bundle|wav|ogg)|androidx.compose.material'
```

[构建脚本 L8–12](../scripts/build-devbox.sh#L8) 只取第一个参数，复合任务需作为单个受信字符串传递，更稳的是分次执行。多个构建使用不同远程目录以免 `rsync --delete` 互相覆盖。所有 Gradle 任务仅在 DevBox 运行。对最终安装包重复 ZIP 和依赖检查，不能以 Debug 代替。

<a id="q4"></a>
### Q4　识别器分块，输入只有一个所有者

**以下调用在 6.3.4 编译通过，实际命中和双手冲突待编译期或真机核验。** `Input` 是应用自定义接口，负责实例映射、所有权和命令。`controls(input)` 挂到唯一承载 3D 的 `SpatialView`，不挂在整个应用或窗口父层。[完整接口与导入](review/SDK_PROBE.md)

```kotlin
@Composable
fun controls(input: Input): Modifier {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val converter = LocalPhysicalLengthConverter.current
    fun m(px: Float) = with(density) { converter.dpToLength(px.toDp(), LengthUnit.Meters) }
    return Modifier
        .pointerInput(ctx, input) {
            detectSpatialTapGesture(ctx, targetedToEntity = TargetEntity.any { input.ball(it) || input.world(it) }) {
                input.tap(it.targetEntity)
            }
        }
        .pointerInput(ctx, input, density, converter) {
            detectSpatialDragGesture(ctx, targetedToEntity = TargetEntity.any { input.ball(it) },
                onDragStart = { _, v -> input.begin(v.targetEntity) },
                onDragEnd = { _ -> input.end(false) },
                onDragCancel = { _ -> input.end(true) }
            ) { v ->
                val d = v.dragAmount
                input.delta(Vector3(m(d.x), -m(d.y), m(d.z)))
            }
        }
        .pointerInput(ctx, input) {
            detectSpatialScaleGesture(ctx, targetedToEntity = TargetEntity.any { input.world(it) }) {
                input.zoom(it.scaleValue)
            }
        }
}
```

1. **命中契约**　探针球使用 `ModelEntity(mesh, mat)`、`CollisionComponent(collisionShape = listOf(shape), physicsMaterial = pm)`、`InteractableComponent()`、`HoverEffectComponent()`。`shape = ShapeResource.createSphere(0.043f)`，`pm = PhysicsMaterialResource()`。球和台座是互斥白名单，过滤空目标、已销毁实例、拖影、粒子、天空、Dock 和任何面板。`TargetEntity.hit(entity)` 可用于指定根及其后代，导入层级要回溯业务实例。不可用无条件 `TargetEntity.any()` 抢所有点击。UI 操作验收包含滚动图鉴时背后的球不动。
2. **采样和坐标**　`dragAmount` 是增量 px。先用 `LocalDensity` 转 dp，再用 `LocalPhysicalLengthConverter` 转 m，按官方示例只翻一次 Y。上面向量仅适用于轴向对齐的父空间。旋转或缩放后，取同一来源空间下的起止点，分别 `parent.convertPositionFrom(point, sourceEntity)` 再相减。`null` 指当前 SpatialContainer 的坐标。不要给位移加平移。把距离阈值放在统一米制坐标中，缩放视觉子树不应暗改命中距离。默认限制在台面工作区，鼠标缺少 Z 时用选中后点台座投放。
3. **仲裁**　分块仅解决事件消费。推荐 `Idle → Drag(instanceId) → Commit/Cancel → Idle`，另有 `Scale(world)`。第一位有效拥有者胜出。拖球中第二只手不改变归属，缩放中忽略合成和点击。已编译的缩放参数为 `onScaleStart = { phase(true) }`、`onScaleEnd = { phase(false) }`、`onScaleCancel = { phase(false) }`，应在生产版第三块接上，`phase` 由应用实现。`scaleValue` 是增量因子，乘积限制到例如 0.8–1.3。不要一边缩放一边用同一手势触发终幕。若实机抢事件，进入显式“调整世界”模式才挂缩放块，普通模式保留 ± 按钮。
4. **只结算一次**　`<0.13 m` 预览，`<0.08 m` 强高亮，只在释放时提交。两个半径 0.043 m 的刚性球接触距离为 0.086 m，若禁止相交则无法到 0.08 m。保留松手确认，或让视觉吸附与实体碰撞分开。台座 `0.28 m` 范围与球对重叠时，仅在明确指向有效投放区且该元素可注入时优先世界，否则选最近的另一实例，等距用稳定 ID。失败弹回、保留双方，不写发现。丢焦、跟踪中断、重置或关场走 Cancel，清预览和所有权，取消后不补发 Tap。每轮有唯一操作号，丢弃同轮重复结束事件。
5. **无需双指针的保底**　基础发射座每次复制一个实例。点 A 再点 B 与拖拽释放共用同一合成命令。点 A 再点世界执行注入。若 3D 选中失效，Dock 允许“选槽 A / B、合成、投放”，仍操作同一批可见 3D 实体。重复点同一实体取消，两个同种实例可合成。不要用 `Set<ElementId>` 表示台面物体。

<a id="q5"></a>
### Q5　两种设备共用玩法，默认桌面始终可用

| 场景 | 启动行为 | 失败后继续玩的方式 |
|---|---|---|
| 模拟器或无已授权平面 | 立即显示固定桌面、明确的水土提示、三窗与重定位按钮。鼠标单击通关。 | 手动上下、远近、复位，免权限。模拟器还有基于摄像头的手部实验模式，切换后会影响鼠标，不把它列为交付依赖。 |
| 真机 | 同样先展示默认桌。用户点“贴合桌面”才申请权限、找桌、显示预览，确认后一次性移动桌根。 | 拒权、权限被撤、追踪暂停、无桌、小桌、超时或锚点移除时给出可恢复提示。保留当前可见位置或显式复位，不突然把世界移到脚下。 |

Stage 属于 Full Space，和 `StageStyle.Full` 是两件事。平面功能只在 Full Space 并获授权后运行。若交付此功能，在 Manifest 的 `application` 外增加 `<uses-permission android:name="com.picovr.permission.SPATIAL_DATA" />`，在有效前台 Activity 动态申请并处理结果。当前主 Manifest 未声明。原始手部骨骼数据另需 `com.picovr.permission.HAND_TRACKING`。本方案用系统手势识别器，不预先请求原始手数据。具体设备权限、手势与几何表现**待编译期或真机核验**。[容器与空间状态](https://developer.picoxr.com/document/spatial-sdk/learn-about-spatial-containers-and-space-states/)

**以下代码已编译，调用者先通过权限检查。** `offer/forget` 只提交候选变化，不在回调线程操作 Entity。

```kotlin
fun track(offer: (PlaneAnchor) -> Unit, forget: (PlaneAnchor) -> Unit): () -> Unit {
    val sub = PlaneTrackingManager.subscribeAnchorUpdate { u ->
        val p = u.anchor
        if (u.event == AnchorUpdate.Event.REMOVED) forget(p)
        else if (p.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD &&
            p.semantics == SemanticLabelType.TABLE) offer(p)
        else forget(p)
    }
    try { PlaneTrackingManager.start() }
    catch (e: Exception) { sub.cancel(); throw e }
    return { try { sub.cancel() } finally { PlaneTrackingManager.stop() } }
}

@MainThread
fun deskPosition(parent: Entity, p: PlaneAnchor) = parent.convertPositionFrom(p.transform.position, null)

suspend fun currentPlanes(): Array<PlaneAnchor> =
    if (PlaneTrackingManager.state == TrackingState.RUNNING)
        PlaneTrackingManager.loadAllAnchors() else emptyArray()
```

- 一个会话只能有一个管理者。先订阅，后 `start()`，进入 `RUNNING` 后补初始快照。以 `anchorUUID` 去重，等待快照期间缓冲增量，合并后按次序重放，避免已删除的桌又出现。停止或离开页面时调用返回的清理函数一次，异常启动也检查是否需要停止，丢弃过期会话的结果。建议等待上限 3 秒，超时不阻塞玩法。
- `boundingBoxSize` 为米制包围盒，先筛能否容纳直径 0.60 m 台座和边距，再用局部 `vertices/indices` 检查实际支撑区域。`transform.position` 位于当前 Stage，确认底部枢轴、朝向、桌面法线和偏移。示例只换算位置，不能证明完整贴合。无合适 `TABLE` 不自动选地板。主线程一次移动共同桌根，不让 3D 内容逐帧追着噪声漂移。这里不承诺跨启动空间锚定。

#### 30 秒录制脚本

**先录一遍纯鼠标自由通关，再录 30 秒引导演示。** 右窗一键开始，复制独立的内存会话，读取同一配方表，依次派发实际生成、合成、注入命令。每一拍检查结果，预热资产后计时。镜头内标注“演示”，支持中途退出。不得写进正式存档或伪造手部追踪。用户只要单指针就能主动触发同一结局。

| 时间 | 镜头内发生的事 | 可核对状态 |
|---|---|---|
| 0–4 s | 水投入发光环出现海面，图鉴高亮水和土 | 0 → 1 |
| 4–9 s | 水+土得泥，泥+土得岛，岛投入台座升起 | 1 → 2，手记两条 |
| 9–14 s | 水火生蒸汽，加风成云，加水成雨，投入雨 | 2 → 3 |
| 14–18 s | 土+雨得植物，投入后树群展开 | 3 → 4 |
| 18–22 s | 植物+水得生命，投入后一个小生物开始巡游 | 4 → 5 |
| 22–26 s | 生命+土得旅者，旅者+岛得村落，投入后亮灯 | 5 → 6 |
| 26–30 s | 火火得星，两星成星系，星系+村落得宇宙，投入后展开星空、停留字幕 | 6 → 7，最后至少留 1.5 s 看全景 |

短段内优先展示投放前后，辅料由图鉴复取，连续配方可压缩动画并在右窗留下轨迹。若最后四秒过密，在 18–26 秒以手记并行展示制星，保留最后一次投放给玩家。每条分镜都可单独复现。核心拍点必须等到状态成功，不能写死延迟后直接跳关。

```bash
pico-cli emulator status --adb-device emulator-5554 --format json
pico-cli app install dist/app-debug.apk --device emulator-5554 --replace
pico-cli app launch com.genesislab.spatial --device emulator-5554
pico-cli capture record --device emulator-5554 --time 35 --out take-01.mp4
```

这是正式版就绪后的建议命令，录制参数经 CLI 帮助核对。每次先核对目标 Online、启动完成、包和版本正确。`--replace` 会保留已有数据。另用干净测试环境验证首次启动与拒权。[deploy-emulator.sh L9–15](../scripts/deploy-emulator.sh#L9) 会重新构建并带 `--grant-permissions`，没有指定设备，不能单靠它做拒权测试。预录 2 秒、结尾留 3 秒后裁 30 秒，逐段回看三窗层、字幕、完整台面、无黑帧、音轨与音画同步。连续三次重播及中途退出后，正式存档摘要必须不变。**本次只有截图和运行日志，未生成或验证 MP4。**

<a id="q6"></a>
### Q6　44 小时范围裁剪和硬验收

采用用户更严格的 **H20**，替换 [设计 L197](DESIGN.md#L197) 的 24 小时。H0=12 月 17 日 13:00，H20=12 月 18 日 09:00，H34=12 月 18 日 23:00，H40=12 月 19 日 05:00。每个里程碑都按 [设计 L174](DESIGN.md#L174) 留 DevBox 构建和单测、本地模拟器安装启动、独立语义化提交证据。下表是新增的产品验收条件，未满足就执行同一行的降级。

| 阶段 | 必交付 | 不接受口头通过的验收 | 到点削减 |
|---|---|---|---|
| M1 · H0–3 | 修依赖和打包，落实候选 40/60 数据、归一化键、纯 Kotlin 合成与提示、演化规则。同步确定 GitHub 可访问性、签名和图片负责人。 | Debug 构建，Release Kotlin 编译，两个运行时图无 Compose Material。JVM 证明主干及全表均 40/40，820 对、60 命中，正确拒绝重复键和悬空 ID。按前 12 条顺序跑到宇宙。 | 暂缓完整持久层和模型生成器。若全表未过，仅打包经测的 16/12，分母同步改为 16。 |
| M2 · H3–6 | 一个 `SpatialView`、原生底座和四球、三窗占位、Dock、资源登记。 | 无权限冷启三次，首屏不等待追踪或文件，中心不被把手挡，取景含真实尺寸岛屿占位，能关闭重开窗。缺 GLB 时保留原生场景。 | 不做自动寻桌。图谱改单行或并入右窗。先保留两窗和可见台面。 |
| M3 · H6–11 | 先做鼠标选 A、B 合成及点击注入，随后加单手拖拽、预览和取消。 | 连做三轮水→海、水土→泥、泥土再加土→岛→注入。错误二元组不丢物，同种不同实例成功，同一实例拒绝，拖出取消无幽灵球，点击 UI 不能合成。 | 砍双手、物理引力、连线、粒子。拖拽不稳退到单击飞合，保留清楚的 3D 飞行与投放。 |
| M4 · H11–15 | 三窗接同一状态，左窗复取、右窗可执行提示及历史、中窗演化进度。实现本地自动保存与重置。 | 连击、关窗重开、冷启动后发现集合与阶段一致。历史去重且最多 20 条。重置后无旧存档回写，截断存档可恢复，提示不推荐锁住的材料。 | 图谱仅显示八段灯和当前配方，提示先给可做的一步，删除搜索、分页和完整连线。 |
| M5 · H15–20 | 八个可辨画面、至少 16 个实际元素、一次真实投放终幕、可逆星空、简短合成与终幕音效、演示脚本。 | **鼠标从新档通关一次，完整演示录制并回看三次。** 海、岛、雨、树、动物、灯、星海各有独立变化。用户可退出并继续玩，演示不写档。保存第一个可安装候选包、SHA-256、提交号与 30 秒样片。 | 用几何树群、一个跳动动物、一簇暖色屋块、单网格星点。关掉所有未经验证的传感器入口。H20 未过就冻结新功能，优先修通关。 |
| M6 · H20–40 | H20–28 补齐单测已过的 40/60，做视觉、图标、材料。H28–34 稳定性验收并完成首次有效提交。H34–40 只修阻断问题。 | 所有宣称的元素能通过图鉴生成并完成配方。按下方矩阵对同一候选包连续运行 ≥30 分钟，验证干净安装、恢复、退出和版本对应。确认提交回执、私有访问与图片规格。 | H28 仍不稳则回退到最近可验证的完整切片，实际数量写入简介。每次换 APK 都重新做关键回归、连续运行与提交号核对。 |
| H40–44 | 上传失败、访问故障和验收补救缓冲 | 12 月 19 日 09:00 前确认最后一次有效提交。 | 冻结美术及玩法，不为可选视频冒险替换可用版本。 |

**P1 的进入条件**　H20 样片、手玩和存档全部通过后，最多选一项真机增强。优先实际可验证的桌面贴合，其次是双手缩放。没有真机则保持默认桌，宣传语改为“在眼前的微缩实验台上造一个世界”，移除“已贴合真实桌面”承诺。

**本届明确删除**　自研流体、刚体沙盒、每元素单独建模、全图实时布局、举太阳控制灯光、时间沙漏加速、云朵拉伸、骨骼动物群、多套导出格式和必须双手才能结束。优先让“投放前后变了什么”一眼可见。

<a id="q7"></a>
### Q7　评审红线和提交检查单

**官方准入和项目工程约束分开执行。** [规则第 2–3 页](https://spaceprogram-cn.picoxr.com/docs/pico-space-program-rules.pdf#page=2)允许根据用途选择功能。作为 Kotlin Spatial 应用，进入 Full Space 本身不决定改报沉浸赛道。[评分表第 5 页](https://spaceprogram-cn.picoxr.com/docs/pico-space-program-rules.pdf#page=5)将多窗口列为交互基本要求，没有规定必须三窗或点名某种 SDK 组件。独立窗口加上跨窗口实际操作是最容易演示的证据。

| 评分项 | 用什么证明 | 容易丢分的做法 |
|---|---|---|
| 创新 25、功能 25 | 让评委手动得到一个新元素，投放并亲眼看到改变，接着发现下一条线索。 | 自动放片、只弹成就、堆 40 个同色换皮球。 |
| 视觉 15、交互 15 | 晶石剪影、同一色彩语义、手势或点击前后有反馈，三窗共享发现进度。 | 字幕挡世界、窗口彼此无关、必须双手、无虚实边界提示。 |
| 完成度 10、路演 10 | 长稳、恢复、开源可复用例子、现场一键复位与一条短路线。 | 把开源当成固定额外分，或把高端 API 数量当卖点。官方总分 100，未承诺 MIT 对应固定分数。 |

#### 先核官方材料

按[官方提交清单和准入条件第 4–5 页](https://spaceprogram-cn.picoxr.com/docs/pico-space-program-rules.pdf#page=4)及[参赛入口](https://spaceprogram-cn.picoxr.com/)逐项验收。

- [ ] 准备可安装、可启动和退出、可恢复的实玩包。说明依赖、账号、环境、操作、版本和已知限制。用同一包做连续 30 分钟无崩溃、卡死或丢档测试，允许短体验循环。核实没有阻断主流程、侵权或明显隐私风险。
- [ ] 作品名称、团队和联系人、赛道、技术栈、内容分类、一句话简介、应用介绍、内容及特性标签齐全。按实际填写 AI IDE、主要模型与用途，已有作品补充迭代证明。
- [ ] GitHub 地址、对应 Commit ID、版本名称与说明、构建维护说明齐全。私有仓库可用，按官方流程配置仅该仓库的只读 Deploy Key 并验证服务可取代码，禁止把密钥、签名口令、私人路径和云服务凭据提交到公开材料。`git remote` 为空只能证明当前本地没配置远端。
- [ ] **平台**图标 JPG/JPEG 1024×1024，≤4 MB。宽海报 2560×1440、方海报 1024×1024，均 JPG/JPEG、各 ≤5 MB。至少一张详情图 2560×1440，JPG/JPEG/PNG、≤5 MB。宣传视频选填。评审截图含模板 UI，不能直接当正式素材。
- [ ] 候选包记录 SHA-256、实际签名校验、`applicationId`、`versionCode`、`versionName`、Git 提交号及构建命令。以候选提交干净检出复建，验证场景 JSON、模型、音频均已跟踪。当前脚本同步工作目录，未跟踪文件可能在本地包里有效、云构建却缺失。规则要求可安装包，未据此推定仅允许某种构建变体。

#### 工程自查

- [ ] **主题**　业务控件只用 `com.pico.spatial.ui.design.*`。每个窗、Dock 与 Stage 都有 `PicoTheme`，颜色及字号使用 `PicoTheme.colorScheme.*` 与 `PicoTheme.typography.*`。例 `Text(s, color = PicoTheme.colorScheme.labelPrimary, style = PicoTheme.typography.titleLarge)` 已实测。源码和双变体传递依赖均排除 `androidx.compose.material*`。`HomeStage.kt:23` 的 `com.pico.spatial.ui.platform.Material` 属于 PICO，清理未用导入即可。Compose runtime、布局修饰符和 3D 材质不属于 Material UI。
- [ ] **命名和线程**　`Entity.setName("elem_water_01")` 使用受控蛇形名，UUID 的连字符不要直接拼进去。主线程执行 Entity、Component 和 Animation 变更。`@MainThread` 是约束声明，后台 IO 回调需切回主线程再动场景。
- [ ] **生命周期**　`SpatialView.initial` 创建一次，禁止在 `update` 或重组中分配。只从场景宿主登记 `registerSystem<LabSystem>()`，打开三窗不能登记三次。退出时停止接收事件，取消任务、订阅、演示和跟踪，`unregisterSystem<LabSystem>()`，`root.destroy()` 递归销毁，随后对自有资源逐个 `close()`，音池 `release()`。同一个资源只释放一次，不关闭借用对象。附件中短命探针没有实现完整资源账本，生产版必须补。
- [ ] **版本**　不接入未经确认的 Experimental API。6.3.4 对实际受限符号检查编译 opt-in 和 Manifest `pico.spatial.use_experimental_api=1`，遗漏可能触发运行期错误，使用还涉及发布风险。此方案没有理由全局开启。见[官方版本说明](https://developer.picoxr.com/document/spatial-sdk/release-notes/)和本地 `experimental-apis.md`。
- [ ] **桌面图标**　[Manifest](../app/src/main/AndroidManifest.xml#L61) 与 [资源数组](../app/src/main/res/values/drawables_3d.xml) 已接好两层、两张 SDF 和扁平图。但五个文件与 Stage 模板逐字节相同。改为自有“浮岛＋晶核”设计，输入 1024² 图层从后到前，资源数组从前到后，SDF 对号，检查 `icon`、`roundIcon` 与桌面悬停效果。替换 `GenesisLab` 显示名、示例文案和 `YourStage`。平台上传图另行导出。
- [ ] **开源**　README 写明工程版本、DevBox 参数、鼠标通关、真机差异、演示复位、数据模型和一个新增配方的测试。公开纯 Kotlin 引擎、校验器和资产生成过程最有复用价值。MIT 仅覆盖拥有授权的原创部分，单列第三方许可，不重新授权 SDK、模板或外部资产。公开前检查未跟踪的设计文件及本机配置，避免泄露内部地址。

<a id="data"></a>
## 三、40 元素、状态架构和性能修订

### 3.1　把“配方树”明确为无序二元配方图

[DESIGN L92–98](DESIGN.md#L92) 的层数与数量正确，4 + 10 + 10 + 8 + 8 = 40，ID 无重复，中文名齐全。表头承诺英文名，实际主要给出英文机器 ID，`daynight`、`human` 等不能直接充当英文展示名。首发只保留中文或补独立本地化字段。九条例子中 `water + earth → mud`、`mud + earth → island` 可直接推导，余下需要先获得岩石、熔岩、云、雨、植物或雷电。仅从例子出发闭包为 **水、火、土、风、泥土、岛屿**。这反映已列数据不完整，不能据此断言一份尚未写出的完整表必有死锁。

**交付给 M1 的候选数据**　[recipes.candidate.json](review/recipes.candidate.json) 保留 40 个 ID、中文名、层级和九条例子。其余 51 条是本次新拟的产品选择。`primary` 和 `alternate` 每行顺序为 `[原料 A, 原料 B, 结果]`。只读复算命令为 `python3 -B docs/review/check_recipes.py`，见[校验脚本](review/check_recipes.py)。候选表尚未放入 APK，也不包含美术映射或正式提示文案。

| 实际运行的检查 | 结果 | 对产品的约束 |
|---|---|---|
| 只开 36 条主配方，每轮用上一轮已有元素扩张至不再变化 | 40/40，每轮新增 7、5、6、6、4、3、2、3 | 验收主干独立可达，避免替代配方遮住断链。 |
| 再加 24 条替代配方 | 40/40，每轮新增 8、8、6、4、5、2、3。所有依赖边拓扑检查无环 | 这里的扩张轮数与演化阶段互相独立。 |
| 含自配的无序二元组 `40×41÷2` | 820 对，60 有效、760 无效，键无冲突，结果不依赖原料顺序 | 全集命中率约 7.3%，靠盲试代价高，提示与投放目标必须常见。 |
| 前 12 条主配方按顺序执行 | 基础 4 + 新增 12 = 16，可取到全部七个关键投放物 | 足以走完 0–7。`fire`、`star` 在主线上就需要两个实例。 |
| 同种配对 | 水、火、土、蒸汽、云、植物、村落、星辰共 8 种 | 必须有复取已发现元素的入口，不能把两份物体按 ID 合并。 |

**闭包证明的前提**是已发现元素永久可复取、基础发射座永不耗尽、有至少两个生成槽，清理台面不清进度。若增加稀缺库存、一次性消耗或前置关卡，要再验证库存和状态迁移。建议先把台面活动球上限设为 8，满时说明原因并允许清理，不能静默删除正在拖的球。

**对玩法的第二轮质疑**　候选表的 `fire + fire → star` 很早就能出现，`star + star → galaxy` 也会提前出现。它们只解锁轨道装饰，世界仍需村落和宇宙才可进入终幕。`sun` 位于 Tier 3、其原料 `star` 位于 Tier 4，说明 Tier 只能做内容分类。若把 Tier 当先后解锁门槛，可能人为锁掉一整支。另有 `mud + lightning → life` 可以跳过植物，所以“已发现生命”也不能直接把演化阶段写成 5。

### 3.2　统一发现、注入和演出

建议将 [L102–111](DESIGN.md#L102) 改成下表。每次只接受下一阶段关键注入，提前投入提示缺什么、保留原物。等价天气或装饰只做当前阶段的局部变化。首次发现可让对应台座轮廓闪烁，不能自动越级。

| 状态 | 唯一推进条件 | 必须可见的差异 |
|---|---|---|
| 0 | 新档 | 空环，四个基础元素已解锁 |
| 1 | 注入 `water` | 海面铺开 |
| 2 | 注入 `island` | 主岛升起，泥土仅作原料 |
| 3 | 注入 `rain` | 云层与雨丝出现 |
| 4 | 注入 `plant` | 草地变绿、树群生长 |
| 5 | 注入 `life` | 至少一个生物开始运动 |
| 6 | 注入 `village` | 屋群亮灯 |
| 7 | 注入 `cosmos` | 星幕和字幕，允许返回台面、重播 |

**阶段 0 对应 UI 1/8，阶段 7 对应 8/8**。若 UI 文案写“完成了几次注入”，则用 0/7 至 7/7。退出星空只清 `showFinale`，永久进度仍为 7。重启恢复已建世界，不强迫用户每次进入全屏效果。

### 3.3　一个写入者，两种生命周期

[设计 L139–168](DESIGN.md#L139) 同时列出多个 Controller、SceneState 与窗口，未规定谁能写进度。初期不必建立一套类对应一个特效。保留实际的 `content/HomeStage.kt` 作为宿主，避免和设计中的 `ui/HomeStage.kt` 并存。以下为应用分层建议，类名均属项目自定义。

```text
鼠标 / 手势 / 三窗 / 演示
        ↓ 统一命令，附 sessionId、operationId、实例 ID
单一 GameStore → 纯 Kotlin reduce → 不可变 Snapshot(revision)
        ├─ 三窗订阅同一份状态，关闭任一窗不销毁游戏
        ├─ 串行存盘，仅正式会话写入
        └─ 场景按差异更新实体，音效与动画各消费一次
场景 ECS 维护每帧位置、速度、插值、命中代理，不反写每帧 UI
```

- **数据**　用稳定 ID 排序的二元键，允许相同原料。`ElementId` 表示发现类型，`InstanceId` 表示台面副本，`operationId` 表示一次事务。成功时同一次提交校验物体、消费两实例、产生一实例、解锁、记历史和发出一次效果。动画结束不再次奖励。失败不销毁，重放同一命令不重复记账。
- **提示**　先检查下一个关键物能否直接投放。否则反查其最短未完成前置，从输入均已发现、结果未发现的边中按主线优先、稳定 ID 排序。展示意象→一个原料→完整可做配方。全发现时显示收集完成或待投放，不做空集合随机选择。图谱默认显示一个主因果链，替代来源按需查看。隐藏尚未启用的条目。
- **生命周期**　应用会话持有纯状态和进度。Activity、Entity、Context、导航对象和面板代理留在各自的展示作用域。关窗重开读取快照，场景重建按已解锁阶段重建视觉，历史效果不重播。Demo 拥有独立命令队列和音效作用域，关闭后销毁临时实体并恢复正式画面。
- **存档**　最少保存 `schemaVersion`、内容版本、`revision`、已发现 ID、成功注入前缀、近 20 条记录。阶段由前缀推导，避免双写。若台面不保存，操作说明明示重进可从图鉴免费取回。单队列后台写入临时文件并原子替换，保留最近有效备份。重置切换存档代数，旧写入必须在提交前被拒绝。损坏档先尝试备份，失败给出明确恢复入口。只在持久化完成后标记已保存。
- **测试缺口**　[当前 JVM 测试](../app/src/test/java/com/genesislab/spatial/ExampleUnitTest.kt) 只验证 2+2。M1 移植 Python 数据检查到生产解析器和实际 `combine`，增加非法 ID、双向重复键、自配、无效对、不足两实例、不可达目标、重复提交、乱序注入、提示必可执行、存档截断、重置与延迟写、Demo 退出。校验器从文件证明图结构，不能证明生产引擎或 UI 已正确实现。

### 3.4　性能和长稳的证据标准

[设计 L130–135](DESIGN.md#L130) 的 <45k 三角面、<80 Draw Calls、≤2 动态灯属于自定预算。90 Hz 每帧约 11.11 ms，**尚未实测真机帧率**。材质缓存节省内存，并不保证跨实体批处理。40 个 2500 面的模型若同时显示就是 10 万面，已经超出预算。只渲染台面活跃实例和已展开世界，图鉴用预生成缩略图。静态树群按材质合并，星点一个网格，雨丝池化，优先用不透明主体。主循环仅查询活动球邻域，禁止每帧创建列表、音效、材质和 Entity。控制透明壳覆盖面积、层数和文本重组。`MeshInstancesResource`、`DrawOrderGroupComponent` 的类型有文档，具体实例化与排序效果**待编译期或真机核验**，保底用合并网格和减少透明层。

`ParticleComponent().apply { isEmitting = true }` 已编译，未证明预设、纹理和发射参数能产生目标效果。先用少量池化几何环和缩放闪光。音效首版用预加载的原创短 WAV 配 `SoundPool`，就绪前静默跳过，限制同时播放数量，支持静音。它提供短反馈，不具备头部追踪定位。需要空间声时再对单个世界声源验证 `ObjectAudioComponent` 路径，未验证前移除“空间音效”宣传。

**候选包长稳矩阵**　锁定同一包和设备，连续运行不重启计时，记录起止时间、崩溃日志、内存、活动实体和注册系统数量，场景切换后确认回到合理基线。真机另测高负载段 CPU/GPU 帧时间、掉帧和热稳态。模拟器数据不能替代真机。

| 时段 | 连续测试内容 | 拒绝放行的现象 |
|---|---|---|
| 0–10 分钟 | 手动合成、同种复制、错误组合、清场、连点与取消，穿插三窗开关 | 一次操作记两笔，吞球，无法选中，窗口越开越多 |
| 10–20 分钟 | 满台面、雨、动物、村落、星幕反复进退，反复播放并中断 Demo | 正式档被改，黑屏，字幕无法退出，音频叠加，相关资源持续增长 |
| 20–30 分钟以上 | 前后台、暂失焦、恢复操作、窗口重建、继续合成，保留已知进度 | 崩溃、卡死、ANR、丢进度、主流程断开或恢复后输入失效 |

计时完成后另做退出、冷启动和进程重建，核对最后一次已保存进度和历史。拒权、缺素材和坏档用独立测试数据验证，避免影响正式档。若只有模拟器，标注设备和未经验证部分，保留默认桌面与点击通关。

<a id="evidence"></a>
## 四、核验记录与限制

| 检查面 | 实际证据 | 仍需验证 |
|---|---|---|
| 工程基线 | 逐份核对 [AGENTS.md](../AGENTS.md)、本机 `PICO-SPATIAL-AGENTIC-TOOLS.AGENTS.md`、[DESIGN](DESIGN.md)、版本目录、应用 Gradle、主 Manifest、两个入口类、Main 和 HomeStage。Android 三项 SDK 均 35，arm64-v8a，AGP 8.13.2、Kotlin 2.1.20。原 `dist/app-debug.apk` SHA-256 为 `0a102d2866fbd482a70ecbdd660dda858836200652706a04b465af803e1586cb`。 | 原 APK 与 Git 提交的一一对应关系未建立。当前没有业务实现可验收。 |
| 工具与知识 | `pico-cli` 1.0.0，`pico-cli doctor` 退出 3，主因为本机无 Android SDK，符合 DevBox 分工。项目知识选择与 `pico-dev-knowledge` 活跃图均为 Spatial 6.3。已查询窗口、Stage、手势、场景资源、平面、特效、清理和发行说明。 | 6.3 知识图覆盖版本线，本文用 6.3.4 实际依赖编译补足补丁版本证据。没有使用其他版本的同名接口推断。 |
| 质量脚本 | `spatial-quality-review/scripts/run_review.py` 对指定源码和配置完成预检，退出 0，候选 0。实验 API 和放置检查完成，未见活跃实验 opt-in 或命中违规。无可用设计色表，样式检查跳过。 | 模板没有业务路径，零命中不能判整体验收通过。 |
| DevBox 隔离副本 | 基于该提交分离远端目录，依赖解析确认 PICO 核心、平台、UI、sense 和 tracking 均为 6.3.4。隔离修改后 `assembleDebug`、`compileReleaseKotlin`、`testDebugUnitTest` 通过。补验缩放回调、平面快照、关闭资源及显式 Stage 的 Debug 和 Release Kotlin 都通过。 | 此次 JVM 任务只覆盖模板。未验收签名 Release 安装、业务 JVM 用例或 Android 仪器测试。 |
| 运行证据 | `emulator-5554`，PICO Emulator 6.3.0。原应用空场景，隔离包三轮构图，最终三窗、Dock、四球、晶体、星点可见。独立包已卸载，原应用已重新启动。[源代码与日志](review/SDK_PROBE.md) · [原图](review/layout.png) | 只验证固定视角和加载。未触发真实游戏、双手、平面、权限、音频、MP4、目标帧率及长稳。无真机结论。 |

**F1–F7 证据分布**　F1 资源生命周期与 F2 线程重组为未知，正式场景尚未编写。F3 状态与分层目标未实现。F4 基线部分符合，存在无效沉浸配置与模板标识。F5 失败恢复未知。F6 只有模板测试及独立数据检查。F7 依赖、打包和提交准备未达标。不给空实现打合格分。

**本地复核索引**　SDK API 路径以 `$PICO_HOME/6.3/agent-vault/spatial/` 为根。以下是本次引用的主要原始资料，仓库内的 `.agents` 为本机配置，提交时不要求把整个 SDK 或技能目录上传。

| 领域 | 文档锚点 |
|---|---|
| 窗口、Stage、附着 | `api-reference/com.pico.spatial.ui.foundation.dsl.md` 中 Immersion、Placement，`ui.foundation.content.md` 中 SpatialView、AttachmentPanel，`ui.platform.containers.md` L214–263、296–320，`ui.platform.md` L656–691。`.agents/skills/spatial-design-to-app/app-reference/containers/{stage,planar}.md`。 |
| 渲染、资源 | `api-reference/com.pico.spatial.core.ecs.md` L1944、2578、3845、5637，`core.ecs.resource.md` 中 Material、MeshResource、ShapeResource、UnlitMaterial。`documentation` 下 `spatial-sdk_resource-management_*`、`spatial-sdk_rendering_image-based-lighting.md`、`spatial-sdk_rendering_particles.md` 和沉浸式教程第 3 阶段。 |
| 输入与追踪 | `ui.foundation.gesture.md` L8–17、182–204、322–357，`core.ecs.md` L1749，`sense.plane.md` L1–54、144–262。`spatial-sdk_interaction_spatial-gesture.md` L418–452，`spatial-sdk_environmental-awareness-(mixed-reality)_plane-detection.md`，`spatial-sdk_tracking_hand-tracking.md`。 |
| 资源所有权与产品 | `spatial-sdk_content-layout-and-presentation_add-3d-content-in-spatialmodelview-and-spatialview.md` L124–144、228–240，`spatial-sdk_audio_spatial-audio-overview.md` L60–66。本机 `spatial-sdk-guideline/reference` 的 ECS、坐标、命中、材料、加载、性能和实验接口章节，`spatial-design-to-app/app-reference/operations/app-icon.md` 与 `spatial-quality-review/references/review-method.md`。 |

<a id="lock"></a>
## 五、Decision Lock · 可直接回填 DESIGN

| 回填位置 | 最终锁定 | 放弃或回退 |
|---|---|---|
| 第 2.1 节 容器 | 单入口 DefaultStage，Full Space，Stage 内一个 SpatialView。保留既有 Application 和启动 Activity。 | 不换模板，不增加第二个默认容器。 |
| 第 2.1 节 混合现实 | Mixed，应用自控星幕与可撤销终幕。 | 不依赖程序写 immersion、重开 Stage 或 HDR。失效时原生星轨加字幕。 |
| 第 2.1 节 窗口 | 三扇同级 Planar WindowContainer，graph 先开，codex / log 分列左右，固定 tag。Dock 用 AttachmentPanel。 | 图谱压缩优先，最低两扇可协作的独立窗。 |
| 第 3.1 节 手势 | 每个识别器独立 pointerInput，球拖、世界缩放互斥，释放单次提交。鼠标依次选择两个元素合成、点台座投放是必测路径。 | 调整模式或 ± 按钮替代双手，Dock 选槽保底。 |
| 第 2.1 / 3.1 节 设备 | 固定桌先出现，真机授权后手动确认 TABLE，居中和远近调节始终可用。 | 不等平面，不要求双手，不承诺未实测的物理锚定。 |
| 第 3.2 节 数据 | 40 元素、36 主配方、24 替代，允许复制和同种配对。H20 至少 16 元素、12 主线。 | 实际发布数量与界面、宣传、提示和测试一致。 |
| 第 3.3 节 世界与 Demo | 空环加七次显式注入，唯一顺序 water → island → rain → plant → life → village → cosmos。Demo 独立不落盘。 | 星辰与星系只做预告。终幕允许一键启动和退出。 |
| 第 4 节 资产与性能 | 原生共享几何保底，少量 Python GLB，单网格星点，ECS 动画，场景级资源登记，所有规定后缀免压缩。 | 取消新 USDZ 管线和高成本粒子，不承诺未测 90 fps。 |
| 第 5 节 状态与存档 | 一个纯 Kotlin 写入者，窗口只读同源快照，场景持有瞬时姿态，序列化原子存档。 | 不把 Entity 放进业务状态，不用重组驱动逐帧动画。 |
| 第 5 节 声音 | 原创短 WAV、SoundPool 预加载、限流、释放。 | 定位声真机验过再宣传。静音可完整通关。 |
| 第 6 节 交付 | H20 有完整切片，H28 冻结内容，H34 首次有效提交，H40 进入上传缓冲。 | 任何时候先保核心操作、30 分钟稳定、对应 GitHub 版本和必需素材。 |

**M1 开工顺序**　先修依赖与免压缩，再将候选数据接入纯 Kotlin 校验及提示，随后把已验证的三窗启动次序移到 M2。提交材料和仓库访问从第一小时并行准备。本文与附件属于评审建议，未修改应用源码、主工程构建配置或原设计，未代为提交赛事。
