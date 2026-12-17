# 6.3.4 隔离验证记录

[返回评审](../RED_TEAM_REVIEW.md) · [第三轮原始截图](layout.png)

## 可复现实验

**范围**　此处保存的是最小 API 试验，窗口只有标题，只有 `Desk` 接到显示路径。`controls`、`track`、`effects`、`reading`、`ExtraChecks.kt` 验证类型，未接入游戏。`LabSystem` 随首次显示自动改变穹顶透明度，星点加载后直接出现。体验版应改为终幕事件触发、同步星点并可撤销。探针没有完整资源登记、交互仲裁、旋转台面、存档或异常恢复，不应整文件替换生产代码。复测使用**隔离副本、独立包名及空闲模拟器**，避免影响真实存档。

1. 取早期工程的独立副本。保留 `namespace` 和 Manifest 启动类。只在副本里设独立 `applicationId`，本次为 `com.genesislab.spatial.review.kfzanpdj`、`versionCode = 17634`，名称改成 Genesis Layout Probe。对副本应用[报告 Q3](../RED_TEAM_REVIEW.md#q3)的 Gradle 改动。
2. 在副本的 `app/src/main/java/com/genesislab/spatial/` 写入下列 `ApiProbe.kt`。保持现有 `Main.kt` 的包名和 `SpatialAppScope` 导入，将入口写成 `fun mainApp(scope: SpatialAppScope) = com.genesislab.spatial.review.windows(scope)`。保留原来的 Mixed 元数据。用后面的 Python 代码在副本根生成两个测试 GLB。
3. 在该副本使用专属 `REMOTE_DIR` 执行 `bash scripts/build-devbox.sh :app:assembleDebug`。专属目录必须与主工程分开，脚本带 `rsync --delete`。确认设备状态、包名没有冲突后安装 Debug 包并启动，冷启等三窗和星幕出现，再核对日志。此次截图的 APK SHA-256 为 `6c3181b09a01a10d4bc9f621cd2356f5e706138522265fcfeb632b2e735a284e`。构建路径和签名变化时不要求相同散列。
4. 附加文件 `ExtraChecks.kt` 用于补验调用签名。该文件是截图后新增的独立编译试验，DevBox 的 `:app:compileDebugKotlin` 与 `:app:compileReleaseKotlin` 都已通过。仅导入 `dsl.*` 时 `StageStyle` 报未解析，正确位置是 `com.pico.spatial.ui.platform.containers`。`StageStyle.Progressive` 是枚举项，`Immersion` 传给显式 `Stage`。附加试验未打开其他 Stage。

### 第三轮可核对日志

```text
12-17 12:39:49.931  6451  6451 I GenesisProbe: dock found
12-17 12:39:49.985  6451  6451 I GenesisProbe: root ready
12-17 12:39:50.070  6451  6451 I GenesisProbe: 演化图谱  ·  1 / 8
12-17 12:39:50.070  6451  6451 I GenesisProbe: codex anchor=true
12-17 12:39:50.091  6451  6451 I GenesisProbe: log anchor=true
12-17 12:39:50.120  6451  6451 I GenesisProbe: GLB loaded
12-17 12:39:50.207  6451  6451 I GenesisProbe: stars loaded
12-17 12:39:50.208  6451  6451 I GenesisProbe: 元素图鉴
12-17 12:39:50.209  6451  6451 I GenesisProbe: 合成手记
12-17 12:39:50.954  6451  6451 I GenesisProbe: fade ready 0.92
```

系统活动中同时有三个 `SpatialStubActivity` 和启动 Activity。截图来自默认视角，原图 2160 × 2158。测试后已卸载隔离包、恢复启动原应用。单帧和日志只证明这个视角的可见性、锚点、模型加载和渐显终值。

## ApiProbe.kt

```kotlin
package com.genesislab.spatial.review

import androidx.annotation.MainThread
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Color4
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.plane.*
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.*
import com.pico.spatial.ui.foundation.gesture.*
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalStageImmersionManager
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import android.util.Log
import com.pico.spatial.ui.foundation.content.panelSize

fun windows(scope: SpatialAppScope) = with(scope) {
    DefaultStage { PicoTheme { Desk() } }
    WindowContainer(id = "graph", form = Form.Planar,
        defaultSize = WindowContainerSize(480.dp, 180.dp)) {
        PicoTheme {
            val nav = LocalSpatialNavigator.current
            Title("演化图谱  ·  1 / 8")
            LaunchedEffect(Unit) {
                nav.openWindowContainer("codex", tag = "main")
                nav.openWindowContainer("log", tag = "main")
            }
        }
    }
    WindowContainer(id = "codex", form = Form.Planar,
        defaultSize = WindowContainerSize(352.dp, 360.dp), placement = {
            val hub = containers.firstOrNull { it.id == "graph" && it.tag == "main" }
            Log.i("GenesisProbe", "codex anchor=" + (hub != null))
            hub?.let { Placement.left(it, 32.dp) } ?: Placement.none()
        }) { PicoTheme { Title("元素图鉴") } }
    WindowContainer(id = "log", form = Form.Planar,
        defaultSize = WindowContainerSize(352.dp, 360.dp), placement = {
            val hub = containers.firstOrNull { it.id == "graph" && it.tag == "main" }
            Log.i("GenesisProbe", "log anchor=" + (hub != null))
            hub?.let { Placement.right(it, 32.dp) } ?: Placement.none()
        }) { PicoTheme { Title("合成手记") } }
}
@Composable fun Title(s: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(s, color = PicoTheme.colorScheme.labelPrimary, style = PicoTheme.typography.titleLarge)
    }
    LaunchedEffect(s) { Log.i("GenesisProbe", s) }
}
@Composable fun Desk() {
    val nav = LocalSpatialNavigator.current
    LaunchedEffect(Unit) { nav.openWindowContainer("graph", tag = "main") }
    val dockSize = panelSize(192.dp, 76.dp)
    val root = remember { arrayOfNulls<Entity>(1) }
    DisposableEffect(Unit) {
        registerSystem<LabSystem>()
        onDispose {
            unregisterSystem<LabSystem>()
            root[0]?.destroy()
            root[0] = null
        }
    }
    SpatialView(modifier = Modifier.fillMaxSize(), attachments = {
        AttachmentPanel("dock", size = dockSize) {
            PicoTheme {
                Button(onClick = { nav.openWindowContainer("graph", tag = "main") }) {
                    Text("布局测试")
                }
            }
        }
    }, initial = { content, panels ->
        val group = Entity()
        root[0] = group
        fun add(e: Entity, x: Float, y: Float, z: Float) {
            e.components[TransformComponent::class.java]?.setPosition(Vector3(x, y, z))
            group.addChild(e)
        }
        panels.entity("dock")?.let { Log.i("GenesisProbe","dock found"); add(it, 0f, 1.138f, -1.46f) }
        val mesh = MeshResource.createSphere(0.043f)
        val pm = PhysicsMaterialResource()
        val shape = ShapeResource.createSphere(0.043f)
        listOf(Color4(0.04f,0.5f,1f,1f),Color4(1f,0.12f,0.01f,1f),Color4(0.73f,0.4f,0.1f,1f),Color4(0.06f,0.95f,0.62f,1f))
            .forEachIndexed { i, color ->
                val ball = sphere(mesh, UnlitMaterial.create().apply { setBaseColor(color) }, shape, pm)
                ball.setName("elem_probe_" + i)
                add(ball, (i-1.5f)*0.14f, 1.232f, -1.46f)
            }
        val sky = dome()
        sky.setName("star_dome")
        add(sky, 0f, 1.5f, 0f)
        content.addEntity(group)
        Log.i("GenesisProbe", "root ready")
        try {
            val model = Entity.loadSuspend("asset://models/test.glb")
            if (root[0] === group) add(model, 0f, 1.355f, -1.52f) else model.destroy()
            Log.i("GenesisProbe", "GLB loaded")
            val stars = Entity.loadSuspend("asset://models/stars.glb")
            if (root[0] === group) add(stars, 0f, 1.60f, 0f) else stars.destroy()
            Log.i("GenesisProbe", "stars loaded")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { Log.e("GenesisProbe", "GLB failed", e) }
    })
}

@Composable
fun reading() = LocalStageImmersionManager.current.currentImmersionLevel.intValue

@MainThread
fun sphere(mesh: MeshResource, mat: UnlitMaterial, shape: ShapeResource, pm: PhysicsMaterialResource): Entity {
    return ModelEntity(mesh, mat).apply {
        setName("elem_water_01")
        components.set(CollisionComponent(collisionShape = listOf(shape), physicsMaterial = pm))
        components.set(InteractableComponent())
        components.set(HoverEffectComponent())
    }
}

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

@MainThread
fun effects(e: Entity, t: TextureResource) {
    e.components[OpacityControllerComponent::class.java]?.opacity = 0.8f
    e.components.set(ParticleComponent().apply { isEmitting = true })
    e.components.set(StageEnvironmentLightingComponent(ImageBasedLightSource.Single(t), 0f))
}

class LabSystem : com.pico.spatial.core.ecs.System() {
    private val q = EntityQueryCondition.hasComponent(OpacityControllerComponent::class.java)
    private var done = false
    override fun update(context: SceneUpdateContext) {
        if (done) return
        for (e in context.scene.queryEntity(q)) {
            if (e.getName() != "star_dome") continue
            val c = e.components[OpacityControllerComponent::class.java] ?: continue
            c.opacity = (c.opacity + context.deltaTime * 0.9f).coerceAtMost(0.92f)
            if (c.opacity >= 0.92f) {
                done = true
                Log.i("GenesisProbe", "fade ready " + c.opacity)
            }
        }
    }
}

interface Input {
    fun ball(e: Entity): Boolean
    fun world(e: Entity): Boolean
    fun tap(e: Entity?)
    fun begin(e: Entity?)
    fun delta(d: Vector3)
    fun end(cancel: Boolean)
    fun zoom(factor: Float)
}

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
```

## ExtraChecks.kt

```kotlin
package com.genesislab.spatial.review

import androidx.annotation.MainThread
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.*
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Color4
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.plane.*
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.*
import com.pico.spatial.ui.foundation.gesture.*
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalStageImmersionManager
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Alignment
import android.util.Log
import com.pico.spatial.ui.foundation.content.panelSize

import com.pico.spatial.sense.base.TrackingState
import com.pico.spatial.ui.platform.containers.StageStyle

@Composable
fun ScaleChecks(input: Input, phase: (Boolean)->Unit) : Modifier {
    val ctx = LocalContext.current
    return Modifier.pointerInput(ctx, input) {
        detectSpatialScaleGesture(ctx,
            targetedToEntity = TargetEntity.any { input.world(it) },
            onScaleStart = { phase(true) },
            onScaleEnd = { phase(false) },
            onScaleCancel = { phase(false) }
        ) { input.zoom(it.scaleValue) }
    }
}

suspend fun currentPlanes(): Array<PlaneAnchor> =
    if (PlaneTrackingManager.state == TrackingState.RUNNING)
        PlaneTrackingManager.loadAllAnchors() else emptyArray()

@Composable
fun closeGraphAction(): () -> Unit {
    val nav = LocalSpatialNavigator.current
    return { nav.closeWindowContainer("graph", tag = "main") }
}

@MainThread
fun disposeOwned(root: Entity, materials: List<UnlitMaterial>, mesh: MeshResource,
                 shape: ShapeResource, physics: PhysicsMaterialResource) {
    root.destroy()
    materials.forEach { it.close() }
    mesh.close()
    shape.close()
    physics.close()
}

val styleCheck = StageStyle.Progressive
fun extraStage(scope: SpatialAppScope) = with(scope) {
    Stage(id = "other_stage", immersion = Immersion(min = 0, max = 100, default = 50)) {
        PicoTheme { Title("沉浸测试") }
    }
}
```

## 两个 GLB 的生成代码

依次执行即可，脚本在当前目录的 `app/src/main/assets/models/` 创建或覆盖 `test.glb` 和 `stars.glb`。仅用于隔离实验。晶体采用近似法线，正式地形应使用归一化三角形叉积并验证绕序。星点为固定种子的 840 个双面小四边形，共 1,680 个三角形。两种材质的可见效果均以实际截图为准。

```python
from pathlib import Path
import json, struct, math
p=Path("app/src/main/assets/models")
p.mkdir(exist_ok=True)
vs=[(0,.072,0),(0,-.072,0),(.062,0,0),(0,0,-.062),(-.062,0,0),(0,0,.062)]
ps=[];ns=[];cs=[]
for i in range(4):
    j,k=2+i,2+(i+1)%4
    for a,b,c in ((0,j,k),(1,k,j)):
        n=[sum(vs[z][d] for z in (a,b,c)) for d in range(3)]
        n=[v/math.sqrt(sum(x*x for x in n)) for v in n]
        for z in (a,b,c):
            ps.extend(vs[z]);ns.extend(n);cs.extend((1.,.76,.05,1.) if z==0 else (.62,.06,1.,1.))
data=b''; views=[]; acc=[]
for i,vals in enumerate([ps,ns,cs]):
    seg=struct.pack('<%df'%len(vals),*vals)
    views.append(dict(buffer=0,byteOffset=len(data),byteLength=len(seg),target=34962))
    data+=seg
    acc.append(dict(bufferView=i,componentType=5126,count=24,type='VEC4' if i==2 else 'VEC3'))
acc[0].update(min=[-.062,-.072,-.062],max=[.062,.072,.062])
g=dict(asset=dict(version='2.0'),scene=0,scenes=[dict(nodes=[0])],nodes=[dict(mesh=0,name='probe_gem')],meshes=[dict(primitives=[dict(attributes=dict(POSITION=0,NORMAL=1,COLOR_0=2),material=0)])],materials=[dict(pbrMetallicRoughness=dict(baseColorFactor=[1,1,1,1],metallicFactor=0,roughnessFactor=.8))],buffers=[dict(byteLength=len(data))],bufferViews=views,accessors=acc)
s=json.dumps(g).encode();s+=b' '*(-len(s)%4)
(p/'test.glb').write_bytes(struct.pack('<4s4I',b'glTF',2,28+len(s)+len(data),len(s),0x4e4f534a)+s+struct.pack('<II',len(data),0x004e4942)+data)

from pathlib import Path
import json, struct, math
import random
p=Path("app/src/main/assets/models")
rng=random.Random(136)
ps=[]; cs=[]
for k in range(840):
    u=rng.random()*math.tau
    t=math.asin(rng.uniform(-1,1))
    d=0.001+0.005*rng.random()**3
    xyz=lambda u,t:(2.16*math.cos(t)*math.sin(u),2.16*math.sin(t),-2.16*math.cos(t)*math.cos(u))
    uv=[(u-d,t),(u,t-d),(u+d,t),(u,t+d)]
    rgb=rng.choice([(1,.87,.37),(.33,.6,1),(.6,.9,1),(1,1,1)])
    for j in (0,1,2,0,2,3):ps.extend(xyz(*uv[j]));cs.extend(rgb)
data=b'';views=[];acc=[]
for i,vals in enumerate([ps,cs]):
    seg=struct.pack('<%df'%len(vals),*vals)
    views.append(dict(buffer=0,byteOffset=len(data),byteLength=len(seg),target=34962))
    data+=seg
    acc.append(dict(bufferView=i,componentType=5126,count=len(ps)//3,type='VEC3'))
acc[0].update(min=[min(ps[i::3]) for i in range(3)],max=[max(ps[i::3]) for i in range(3)])
g=dict(asset=dict(version='2.0'),scene=0,scenes=[dict(nodes=[0])],nodes=[dict(mesh=0,name='probe_stars')],meshes=[dict(primitives=[dict(attributes=dict(POSITION=0,COLOR_0=1),material=0)])],materials=[dict(doubleSided=True,extensions=dict(KHR_materials_unlit={}))],extensionsUsed=["KHR_materials_unlit"],buffers=[dict(byteLength=len(data))],bufferViews=views,accessors=acc)
s=json.dumps(g).encode();s+=b' '*(-len(s)%4)
(p/'stars.glb').write_bytes(struct.pack('<4s4I',b'glTF',2,28+len(s)+len(data),len(s),0x4e4f534a)+s+struct.pack('<II',len(data),0x004e4942)+data)
```
