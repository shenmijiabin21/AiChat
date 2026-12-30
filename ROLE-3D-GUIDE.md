# AiChat 3D 角色接入与服装交互开发指南

[返回第三版设计](DESIGN-V3.md) · [现有入口](#today) · [添加模型](#models) · [手势和角色回应](#gesture) · [换装](#wardrobe) · [拉扯与撕裂](#cloth) · [验收](#delivery)

第 1 节标明当前可执行的操作。独立单品网格衣柜、布料物理和 AI 事件协议仍为后续设计，示例字段尚无对应接口或数据库表。新增能力应保留现有私聊、全屏、半屏和本地导入路径。

<a id="today"></a>
## 1. 现在怎样添加和使用角色

| 目的 | 现在的操作 | 生效范围 |
|---|---|---|
| 体验新人物（仅预览） | 打开好友私聊 → 右上角「更多」→「3D 角色体验」→「导入 VRM」→ 选择本地 .vrm 文件 | 复制并校验后作为候选显示在场景中；渲染层确认首帧成功才保存为当前好友的 3D 形象，失败保留原形象。点击「内置」恢复默认模型 |
| 给好友固定不同外观 | 好友编辑页的「3D 形象」→ 选择 VRM / 恢复内置，保存资料后生效；或在 3D 舞台导入（首帧成功即保存） | 每个好友独立绑定一个本地 VRM（`friends` 外的 `friend_models` 表），切换会话和重启后分别恢复；未绑定或文件缺失时回退内置人物 |
| 查看全身和动作 | 在半屏点「全屏」，滑动手指改变注视方向；轻点、抚摸、长按头发、脸、手、袖口或身体得到不同本地反应；长按任意衣物位置后拖动可局部拉伸；空白处拖动旋转视角，双指缩放，双击空白复位 | 轻点手或身体仍会挥手；拖动不会误触轻点。局部拉伸/破口仅限内置人物的主角衣物（上衣、下装、鞋），任意部位均可，松手回弹 |
| 增加第二个人物 | 点击「加入伙伴」，再点「返回单人」退出 | 按需加载同一内置 VRM 的第二个实例，发色、衣服配色、挥手侧不同。没有邀请真实好友，也没有创建群聊 |
| 给内置人物更换单品 | 3D 舞台点「衣柜」→ 选上衣、下装或鞋即时预览 →「保存穿搭」或「取消」 | 仅内置模型（`Tops_` / `Bottoms_` / `Shoes_` 材质）可换，按好友保存穿搭键（`friend_models.outfit`）；导入 VRM 保留原装，演示伙伴不受影响 |
| 增加一件可换、可拉扯的衣服 | 当前导入入口接收完整人物，服装包需按第 4、5 节另做 | 内置人物已支持上衣、下装和鞋的材质变体（v0.9.2）、任意部位的可逆拉伸回弹（v0.9.3，v0.9.6 不限部位）与局部视觉破口和修复（v0.9.4，v0.9.6 覆盖全部内置衣物）；独立蒙皮单品网格、真实裂边尚未实现 |
| 把衣物拉出破口并修复 | 长按上衣、下装或鞋的任意位置拉到接近最大并保持约 0.45 秒，出现沿拉力方向的破口；衣柜面板「撤销破口」「修复衣物」 | 作用于内置人物主角的全部衣物（每件最多 4 处，合计最多 12 处）；不限部位并允许成人向展示；视觉破口不产生独立裂边、不写入好友数据；换装、换模型、重新载入或退出舞台后不保留 |

### 1.1 代码调用顺序

1. [ChatScreen.kt](app/src/main/java/com/aichat/app/ui/chat/ChatScreen.kt) 的 `ChatTopBar` 切换 `StageMode`。私聊用好友 ID 隔离 `RoleStage` 的组合状态。群聊不显示此入口。
2. [ChatViewModel](app/src/main/java/com/aichat/app/ui/chat/ChatViewModel.kt) 通过 [RoleModelRepository](app/src/main/java/com/aichat/app/data/repository/RoleModelRepository.kt) 观察当前好友的 `RoleModelStatus`（有效引用 / 文件缺失回退）。舞台的 `modelRef` 为已绑定引用，`pendingModelRef` 为已复制校验但尚未提交的候选。
3. [RoleStage.kt](app/src/main/java/com/aichat/app/ui/chat/RoleStage.kt) 加载本地 [index.html](app/src/main/assets/role/index.html)。`StageClient.shouldInterceptRequest()` 按白名单返回资源；`bound.vrm` / `candidate.vrm` 只通过 `openModel` 回调读取已登记引用，网页拿不到任意文件路径。收到 `stage-ready` 后，`syncSize()` 将原生像素尺寸传给 `window.stageSize()`。消费或编辑页路径为：`pick → RoleModelStore.saveFromUri()`（[RoleModelValidator](app/src/main/java/com/aichat/app/data/rolemodel/RoleModelValidator.kt) 结构校验）→ 写入 `filesDir/role_models/<uuid>.vrm`。
4. 默认走 [scene.js](app/src/main/assets/role/scene.js) 的 `useDefault() → readActor(true) → portrait.vrm`。已绑定模型走 `window.showVRM('b<rev>','./bound.vrm')`，候选模型走 `window.showVRM('c<rev>','./candidate.vrm')`；成功回传标题 `shown-<id>` 后由原生 `confirmRoleModel()` 提交绑定，失败回传 `failed-<id>` 保留原绑定并清理候选文件。
5. `checkModel() → GLTFLoader.parseAsync() → VRMLoaderPlugin → VRMUtils.rotateVRM0() → 骨骼检查 → 包围盒居中和缩放 → replace()`。连续选择时丢弃过期加载结果并释放资源；提交绑定按引用计数清理旧文件（克隆好友共用同一引用时保留）。
6. `resume() → layout() → draw() → actor.pose() → vrm.update(dt) → renderer.render()`。主角由 `lead` 持有，`portrait` 用于恢复默认，`guest` 由伙伴按钮延迟创建。[gesture.js](app/src/main/assets/role/gesture.js) 负责手势阈值判断，`scene.js` 负责部位拾取、镜头和动作；[studio.js](app/src/main/assets/role/studio.js) 负责房间，[portrait.js](app/src/main/assets/role/portrait.js) 负责内置人物材质和接触阴影。
7. 单品换装：舞台顶部「衣柜」打开三槽位面板。选择单品时用 `window.showOutfit('<规范键>')` 即时预览，场景的 `lead.applyOutfit()` 改材质颜色和上衣滚边 uniform；「保存穿搭」调用 `ChatViewModel.saveRoleOutfit()` → `RoleModelRepository.setOutfit()` 写入 `friend_models.outfit`（Room v14），「取消」或写入失败则用已保存键回滚预览。场景在加载、替换内置人物和 `resetRole()` 后都按当前键重新应用；导入模型 `wardrobe` 为 false，返回 `unsupported`。
8. 衣物拉伸：长按命中任一布料材质（`Tops_` / `Bottoms_` / `Shoes_`，`material.userData.grab` 存在）的三角形后进入 `grab` 状态，不限部位（v0.9.6）；`grabHandle()` 记录三角形索引与重心权重，`anchorLocal()` 用 `SkinnedMesh.getVertexPosition()` 按当前骨骼姿势重建锚点。`updateGrab()` 把指针射线与初始锚点平面求交，换算到蒙皮后的网格局部空间并用 `clampStretch()` 限制幅度；松手后 `updateCloth()` 用 `stepSpring()` 阻尼回弹到零位移。第二指、取消、退后台、换人、换装或 WebGL 丢失都会结束抓取，取消不补发互动事件。
9. 局部破口与修复：抓取时 `updateCloth()` 用 `stretchRatio()` / `accumulateStrain()` 累计超过阈值（最大拉伸的 85%，持续 0.45 秒）的时间，`tearReady()` 后 `formTear()` 把绑定姿态中心与经 `bindDirection()` 换算的轴线写入命中衣物网格的 `userData.tears` 并同步到材质 uniform 数组；着色器据此 `discard` 碎片并压暗边缘。`pickAt()` 用 `tearContains()` 跳过破口、命中下层表面。衣柜「撤销破口」「修复衣物」调用 `window.undoTear()` / `window.repairCloth()`，撤销按形成序号跨三件衣物回退最近一处，修复清空全部衣物破口。
10. 互动事件：`emitInteraction()` 组装 `interactionEnded` 事件并同源 fetch 上报；`StageClient` 在 `__role/interaction` 路径解析、校验会话后回调 `RoleStage.onRoleInteraction`，再交给 `ChatViewModel.onRoleInteraction()`。`RoleInteractionGate` 负责好友/实例过滤、去重与 4 秒冷却，只更新 `ChatUiState.recentRoleInteractions`（最多 8 条，仅内存）。

### 1.2 已知限制与排障

- Android WebView 需要 WebGL 2 和 ES 模块导入映射。已移除 Q 版和备用画布。图形初始化失败时保留关闭入口，回到普通聊天。
- 半屏空白先读原生宽高、设备像素比、画布的 clientWidth/clientHeight 和 width/height。小米 15 曾出现缓冲区 553 × 414、显示区域 369 × 0。保留原生尺寸同步和 CSS 显式宽高，旋转、键盘弹出、半全屏切换后一起更新相机与触摸坐标。
- 双人半屏中央可能只有同色窗户。此前按一列像素判断空白导致 GL 0 仍中断绘制。不要恢复该判断。排障时同时看错误、上下文、实际画面及帧循环。
- 快速切换导入、返回内置或离开页面时，核对 `revision`、当前实例和释放顺序。渲染失败与文件解析失败要分开提示。
- 手势按每根手指独立状态：累计路径超过 14 CSS 像素进入抚摸，原地按住 450ms 进入长按；轻点还要求按下与抬起是同一角色的同一部位且时长不超过 380ms。空白拖动超过 6 CSS 像素交给镜头，双指缩放范围 0.75–1.6。第二根手指加入、pointercancel、lostpointercapture、切后台、切换模型和 WebGL 丢失都会结束手势，不补发轻点或互动事件。
- 命中部位由材质名（内置模型的 Hair、Face、Cloth、Skin 约定）和蒙皮权重的主要骨骼共同判断；没有蒙皮权重或无法识别的自定义模型会回退到身体区域。
- 单品换装目前只是内置模型的材质变体：上衣、下装、鞋使用 [wardrobe.js](app/src/main/assets/role/wardrobe.js) 中的颜色与滚边参数，只识别 `Tops_`、`Bottoms_`、`Shoes_` 材质名；没有独立网格、布料遮罩或版型变化。导入的 VRM 与演示伙伴不参与换装（仅在 `modelRef == null && pendingModelRef == null` 时显示「衣柜」）。
- 拉伸与破口作用于内置人物主角的全部内置衣物（`Tops_` / `Bottoms_` / `Shoes_` 材质），不限部位（躯干、下装/裙摆、腿部、袖口、鞋面均可命中）；是顶点/片元着色器里的局部效果，不改变网格、纹理、骨骼或碰撞；位移上限与影响半径在 [cloth.js](app/src/main/assets/role/cloth.js) 中，按模型局部单位计。导入模型和演示伙伴的长按仍保持原来的本地回应。
- 每件衣物最多 4 处破口（`TEAR.MAX`），三件合计最多 12 处；不改变网格和 CPU 蒙皮，拾取用纯几何椭圆近似屏幕上的锯齿边缘。破口不写入 Room 或备份，「撤销破口」跨衣物按形成顺序只移除最近一处，不是完整撤销栈；换装、换模型、重新载入或退出舞台直接清零。不设部位或衣物白名单、不做内容过滤，允许成人向展示。
- 互动事件通道依赖同源 fetch 被 `StageClient` 拦截：改动 CSP 时必须保留 `connect-src 'self'`，改动 `StageClient.shouldInterceptRequest()` 时必须保留 `__role/interaction` 分支，否则事件会被静默丢弃（本地反馈仍正常）。事件只在当前私聊内存中，切换好友、关闭舞台或重建 ViewModel 后清空。

<a id="models"></a>
## 2. 开发者如何增加模型

### 2.1 资源准备与预览

1. 从 VRoid Studio 导出，或取得有明确授权的 VRM。记录作者、版本、来源、商用、修改、再分发和用途限制。应用内分发需核实模型、衣物、动作、纹理各自授权。[当前模型许可](app/src/main/assets/role/portrait-LICENSE.txt)只覆盖对应文件。引用 [filament-lab 代码](https://github.com/guishiw/filament-lab/blob/main/LICENSE)时另保留其 MIT 声明。
2. 当前接受 GLB 2 容器中的 VRM 0.x 或 1.0 扩展。单文件上限 **32 MiB**，单一内嵌缓冲区，图片用 bufferView 内嵌。外链图片、散装 glTF、单件 GLB 和只改扩展名的 FBX 不符合现有导入路径。Android 的 LimitedStream 和 JS 的 checkModel 都有限制。
3. 现有代码显式要求 humanoid、head、leftUpperArm、rightUpperArm 及有效模型高度。建议另核对下臂、手腕、胸部、眼球、blink、happy 和弹簧骨骼。缺可选项时仅停用相关表现，不能承诺所有模型都具备相同动作。
4. 先用「导入 VRM」验证朝向、脚底、衣服遮挡、发梢摆动、眨眼、挥手和半屏取景，再决定是否内置。当前统一缩放到场景高度 1.98，头饰、长裙或道具可能放大包围盒，必要时给该模型单独设置镜头锚点。

### 2.2 替换默认模型或新增第二款

**只替换默认人物**时，现有加载路径为 [portrait.vrm](app/src/main/assets/role/portrait.vrm)。同步更新许可文本和来源，并逐项核对 `readActor()` 中的内置分支。现有 `builtin` 同时决定文件来源、`preparePortrait()`、`stylePortrait()` 和头骨缩放 0.88。直接换文件可能使新角色的头部、明暗或纹理异常。新模型先保留原材质和原比例，再按资源逐项适配。

**保留现有角色并增加新角色**时，建议按以下顺序扩展。

1. 在 `app/src/main/assets/role/models/` 下按稳定 ID 分目录保存模型、授权和版本信息。保留旧默认路径，避免已有入口失效。
2. 由原生端维护 ID 到资源的白名单映射，按 `application/octet-stream` 提供模型。新增脚本也要登记到 StageClient 的白名单。禁止把外部传入的文件路径拼到 assets 路径。
3. 将 `readActor(builtin, companion)` 拆为模型描述和实例参数。分别传入模型来源、材质方案、头部缩放、挥手侧和配色。未知模型默认保留原材质，新增角色无需伪装成现有 pixiv 模型。
4. 将伙伴按钮固定的 `readActor(true, true)` 改为按选中好友取模型。每个实例拥有自己的骨骼、表情、视线、动作、衣物状态和资源释放句柄。允许共享只读原始文件，避免一个实例换色或释放纹理影响另一个。
5. 增加预览、应用和恢复默认入口。新模型完整加载并成功绘制后再提交绑定，失败时保留原模型。现有 `loaded-<revision>` 仅用于预览回执，持久化需要额外确认首帧成功。

下列清单仅用于说明将来需要哪些信息，当前项目不会自动读取。

```json
{
  "id": "studio-01",
  "version": 1,
  "source": "bundled",
  "asset": "models/studio-01/avatar.vrm",
  "license": "models/studio-01/LICENSE.txt",
  "materialProfile": "original",
  "headScale": 1.0,
  "rigProfile": "studio-01-v1",
  "outfits": ["casual-01"]
}
```

### 2.3 按好友长期保存（v0.9.0 已实现）

从[好友编辑](app/src/main/java/com/aichat/app/ui/contacts/FriendEditScreen.kt)的「3D 形象」进入形象选择；也可在私聊 3D 舞台「导入 VRM」。好友 ID 关联模型引用（`friend_models.modelRef`，指向 `filesDir/role_models/<uuid>.vrm`），Room 只存索引与绑定，模型二进制复制到应用私有目录而不是保留临时 URI。当前每个好友只绑定一人和一个模型，版本、套装和单品参数仍留给第 4 节的衣柜设计。

- 装载优先级：本次待提交候选、好友已保存的模型、默认内置人物。原绑定文件缺失时舞台回退内置并提示重新导入，不覆盖已有绑定；启动时 `RoleModelRepository.observeStatus` 也按同一规则回退。
- 导入流程：`OpenDocument → RoleModelStore.saveFromUri()` 读取上限 33,554,433 字节并在写入前用 [RoleModelValidator](app/src/main/java/com/aichat/app/data/rolemodel/RoleModelValidator.kt) 检查 GLB 2 容器、VRM 扩展、单缓冲区内嵌贴图；场景 `shown-<id>` 首帧成功后才由 `confirmRoleModel()` 写入绑定，失败或取消清理候选文件。好友编辑页的候选在保存资料时提交，离开页面时清理。
- 文件按引用计数清理：删除好友、恢复内置、替换绑定、克隆好友（共用引用，不复制文件）均在事务外检查 `friend_models` 是否仍引用同一文件。
- [FriendEntity](app/src/main/java/com/aichat/app/data/local/FriendEntity.kt) 的 `model` 已表示对话模型，不能复用作 3D 文件 ID。形象与头像、人格、聊天模型分别管理。
- 兼容：Room v13（`MIGRATION_12_13` 只建 `friend_models` 表与 `modelRef` 索引）；完整备份 v9 导出 `friendModels` 并在 ZIP 中携带仍存在的 `role_models/` 文件，导入时校验包内模型、跳过缺失文件并提示；单角色配置包 v4 只导出引用，导入时仅当本机已有该引用文件才沿用。

<a id="gesture"></a>
## 3. 从轻点挥手扩展到自由触摸和互动

### 3.1 手势识别和事件归属

当前实现位于 [scene.js](app/src/main/assets/role/scene.js) 和纯逻辑模块 [gesture.js](app/src/main/assets/role/gesture.js)。每根手指保存独立状态：按下时做射线和部位拾取；累计路径超过 14 CSS 像素进入抚摸，原地按住达到 450ms 进入长按；抬手时路径不超过 14 CSS 像素、时长不超过 380ms 且按下与抬起为同一角色同一部位才构成轻点，来回拖动再回原点会因累计路径过长而不再算轻点。空白处拖动超过 6 CSS 像素旋转视角，双指缩放 0.75–1.6，双击空白复位。`setPointerCapture` 绑定首次命中的角色；第二根手指加入时取消当前手势，pointercancel、lostpointercapture、切后台、切换模型和 WebGL 丢失都会结束手势且不触发互动。

下表为手势分工：轻点、抚摸、长按、空白拖动和双指缩放已在 v0.9.1 实现（待真机验收）；长按内置人物任意内置衣物进入局部拉伸与回弹已在 v0.9.3 实现、v0.9.6 起不再限制部位（待真机验收）；「点选衣物」与导入模型/演示伙伴的抓取仍为后续。第一版物理只允许一个抓取点，具体时长和位移阈值通过真机调整。

| 输入 | 如何识别 | 反馈及冲突处理 |
|---|---|---|
| 轻点 | 按下和抬起在同一目标，累计移动小且持续时间短 | 头发轻摆、转头注视、手部打招呼。保留当前挥手作为缺少专属动作时的回退 |
| 抚摸 | 沿同一区域连续移动，根据路径长度、速度和方向识别 | 平滑驱动视线、表情和发束。结束时只生成一次互动事件 |
| 长按抓住衣物 | 首次命中支持抓取的衣物，按住达到时长后锁定角色与单品 | 显示抓取位置，进入局部拉伸。不能抓取的单品保留普通触摸 |
| 拖动与松手 | 已抓取时沿拖动平面更新目标，抬起释放 | 回弹或触发已启用的破损规则。拖动后不再执行点击 |
| 空白处拖动、双指缩放 | 未锁定抓取时交给镜头 | 建议单指旋转、双指缩放和平移。抓取中加入第二指时先取消抓取，避免意外损坏 |
| 点选衣物 | 从衣柜进入编辑状态后点中服装 | 高亮对应槽位，打开替换面板，编辑期间暂停拉扯和聊天动作 |

v0.9.6 起，长按命中内置人物主角的任意衣物（上衣、下装、鞋）都会锁定该角色与命中衣物并进入局部拉伸与破口，不限躯干、腿部、袖口等部位；非布料表面（头发、脸、皮肤）仍是本地注视和表情回应。衣柜内「点选衣物」与导入模型/演示伙伴的抓取仍按第 4、5 节推进。

建议调用顺序如下。

1. 按下时以画布可见边界换算标准化坐标，调用 `Raycaster.setFromCamera()`。先排除地面、阴影、隐藏角色和不可拾取的轮廓层。按距离取最前可见表面，透明破口需按相同 UV 遮罩跳过。
2. 在加载时建立命中表，保存实例 ID、骨骼区域、衣物 ID 和网格引用。角色身体用头部球体、四肢胶囊等随骨骼更新的代理区域，服装精确拾取保留三角形索引、重心坐标、UV 和局部法线。衣物优先取实际命中的外层。
3. 识别抓取后调用 `setPointerCapture(pointerId)`，绑定首次命中的实例和衣物版本。越过另一角色时不转移。用动画后的三角形顶点重建锚点，避免角色呼吸或转身把静止的手指算成强拉。
4. 统一处理 pointerup、pointercancel、lostpointercapture、切屏、切后台、换衣、换模型和 WebGL 丢失。取消时释放约束、清理指针、取消震动，不触发撕裂、挥手或 AI 事件。
5. 触摸压力仅作辅助。部分安卓设备不报告真实压力，主要依赖相对位移和速度。原生输入栏、消息列表和工具按钮优先消费各自的事件。

v0.9.1 已实现第 1、3、4、5 步的基础部分：标准化坐标、初次命中锁定、pointer capture 和全部取消路径。v0.9.3 起第 2 步为内置衣物建立了命中三角形、重心权重和随骨骼更新的抓取锚点，v0.9.6 起覆盖上衣、下装与鞋且不限部位；身体碰撞代理仍未建立。

### 3.2 本地反应与 AI 回应

本地立即播放短动作。v0.9.1 的角色实例保存一个当前动作（轻点、抚摸、长按），`pose()` 每帧按动作种类与部位叠加头部、手臂和表情权重，并保留待机呼吸、眨眼和视线跟随；动作结束或取消后平滑回落到待机。轻点头发、脸、手、袖口、身体和背景已有不同反馈；抚摸按部位维持动作，长按在松手后回落。

现有原生端通过 evaluateJavascript 下发命令，网页通过标题报告就绪和加载结果。v0.9.5 起互动事件通过同源通道上报到原生端（见下）。页面仍把最近 32 条 `interactionEnded` 事件放在 `window.__roleInteractionQueue`（字段如下）用于调试；当前不会触发模型请求，也没有口型联动。

```json
{
  "type": "interactionEnded",
  "eventId": "evt-42",
  "stageSession": "stage-3",
  "actorId": "lead",
  "gesture": "stroke",
  "region": "hair",
  "durationMs": 860,
  "intensity": 0.35
}
```

**事件通道（v0.9.5 已实现，待真机验收）**：`emitInteraction()` 把事件拼成一行 `eventId|stageSession|actorId|gesture|region|side|durationMs|intensity`，用同源 `fetch('./__role/interaction?d=…')` 上报，由 [RoleStage.kt](app/src/main/java/com/aichat/app/ui/chat/RoleStage.kt) 的 `StageClient.shouldInterceptRequest()` 拦截。页面就绪时原生下发 `window.setStageSession('stage-N')`；会话号不一致、字段不在白名单或超出范围（时长 0–1800000 ms、强度 0–1）的事件直接丢弃。通过校验的事件回到主线程交给 `RoleStage.onRoleInteraction`，再进入 [ChatViewModel](app/src/main/java/com/aichat/app/ui/chat/ChatViewModel.kt) 的 `onRoleInteraction(friendId, event)`：只接受当前私聊好友的 `lead` 事件（演示伙伴 `guest` 与群聊一律拒绝），[RoleInteractionGate](app/src/main/java/com/aichat/app/domain/role/RoleInteractionProtocol.kt) 按「好友 + 会话 + eventId」去重并做 4 秒冷却，最近 8 条只保存在 `ChatUiState.recentRoleInteractions` 内存中。

**仍未实现 / 待确认**：事件不写数据库或长期记忆，也不触发模型请求、不计费；是否/何时用这些事件触发付费 AI 回应、冷却时长与长期记忆规则待确认（见第 6 节）。离线或原生端未接入时 fetch 失败不影响本地反馈。后续 AI 只能返回支持的动作和表情名称，不能执行任意脚本或直接改写衣柜。

<a id="wardrobe"></a>
## 4. 从整套切换到自由换衣

### 4.1 先判断模型是否支持

已核对当前 `portrait.vrm`。它有 Body、Face、Hair 三个 glTF 网格。Body 包含五组 primitive，材质分别为 `Body_00_SKIN`、`Bottoms_01_CLOTH`、`Shoes_01_CLOTH`、`Tops_01_CLOTH`、`HairBack_00_HAIR`。因此可以按材质定位上衣、下装和鞋的候选部件。不能隐藏整个 Body。实际加载后需检查子网格、材质数组与 geometry.groups，避免把头发或皮肤一起切掉。

先检查遮挡区域有没有完整的底层网格。某些模型在衣服内部省略了身体表面，直接透明或移除会露出空洞。保留匹配的基础内搭，或在建模工具中补齐必要的底层和边界。若缺少可用底层，只提供整套替换或调色。现有 22 组 VRM 弹簧骨骼不能直接提供任意衣物的布料求解。

| 资产条件 | 可先交付的能力 | 额外准备 |
|---|---|---|
| 衣服与身体合并且无法独立控制 | 完整 VRM 套装切换 | 为每套关联相同好友，重新校准身高和镜头 |
| 单品材质和 UV 可区分 | 染色、纹理预览、局部磨损 | 单品遮罩、独立材质实例、贴图授权 |
| 单品独立蒙皮、骨架和体型适配 | 上衣、下装、鞋袜、头饰等分槽替换 | 绑定映射、体型变形、互斥或占用槽位、身体遮挡范围 |
| 有独立模拟网格和约束数据 | 抓取、回弹、摆动、受力破损 | 固定权重、碰撞体、接缝、可撕区域和复原数据 |

### 4.2 制作与接入一件新外套

1. 在 Blender 等工具中导入授权允许修改的基体。沿同一静止姿势制作外套，保留坐标轴、尺度、骨骼层级和绑定矩阵。转移并清理权重，检查肩、肘、袖口和腰部在挥手、抬臂、弯腰、坐姿时的表现。
2. 输出可单独加载的蒙皮网格和材质。准备基础色、法线、粗糙度、染色遮罩、独立损伤 UV。左右袖共用镜像 UV 时需要额外 UV 通道或部件遮罩，防止只撕左袖却两侧同时破损。
3. 建议每件资产声明 `itemId / version / slot / occupiedSlots / rigProfile / bodyProfile / mesh / material / hideRegions / clothProfile / license`。整套可占多个槽位。普通 GLB 单品需独立的加载器和资源路径，不能直接走要求 VRM 扩展的 checkModel。
4. 通过稳定骨骼映射把衣服绑定到目标角色的实际蒙皮骨骼。检查关节索引、逆绑定矩阵、静止姿势和变形目标。骨骼名称相同也可能权重不兼容。避免把整件外套直接挂到胸骨或重复施加整个人物的缩放。
5. 进入衣柜先保存旧穿搭快照，后台加载并验证新单品。预览成功后一次切换衣物、遮挡区域、拾取表、碰撞体和物理约束。用户确认后才保存。取消、失败或过期请求恢复上一套，释放未使用的几何体与纹理。
6. 服装切换保持当前好友、表情、聊天、镜头与另一位角色不变。AI 搭配和自主换装建议复用同一校验与提交逻辑。用户正在试衣或抓取时，延后自动换装。

### 4.3 已实现：内置人物材质单品换装（v0.9.2，待真机验收）

当前先交付第 4 节里「单品材质可区分」的材质变体路径：同一内置基体上换上衣、下装和鞋的颜色与上衣滚边。它不新增网格、不改变版型，也不涉及遮挡区域和蒙皮权重。

- 单品清单在 [wardrobe.js](app/src/main/assets/role/wardrobe.js)（颜色/滚边参数）和 [RoleOutfit.kt](app/src/main/java/com/aichat/app/data/rolemodel/RoleOutfit.kt)（ID 与中文标签）中维护，`app/src/test/js/wardrobe.test.mjs` 校验两边的单品 ID 一致。当前上衣 `top-cream / top-sailor / top-ink`，下装 `bottom-slate / bottom-plum`，鞋 `shoes-cocoa / shoes-ivory`。
- 场景按材质名前缀定位 `Tops_01_CLOTH`、`Bottoms_01_CLOTH`、`Shoes_01_CLOTH`，只改当前实例自己的材质颜色和 `uTrim` / `uTrimStrength` uniform；原始颜色在首次改动前保存，用于回默认单品。glTF 每次加载都会新建材质，所以换装不影响演示伙伴或缓存的内置人物。
- 键格式为 `top|bottom|shoes` 的规范键。`RoleOutfit.sanitize()` 会把未知或缺失槽位回退默认；`window.showOutfit()` 只接受规范键，非法输入返回 `invalid`。默认穿搭不落库：没有模型引用时保存默认穿搭会删除该行。
- 持久化：Room v14 的 `MIGRATION_13_14` 只新增 `friend_models.outfit` 可空列；绑定或替换模型、「内置」恢复都保留该键。完整备份升至 v10，`friendModels` 条目携带 `outfit`；没有模型引用、只有穿搭的记录也能恢复（该好友按备份状态回到内置人物，未知单品按默认槽位规范化）。单角色配置包 v4 仍不携带穿搭。
- 预览、保存、取消与回滚：选择单品即预览；「保存穿搭」写入成功后保留预览并关闭面板；「取消」或写入失败时用已保存键调用 `window.showOutfit()` 回滚场景，面板选择回到已保存值。
- 导入模型和候选形象期间不显示「衣柜」；导入 VRM 保留自己的材质与服装。切换回内置人物后按该好友已保存的穿搭显示。
- 验收建议：半屏、全屏分别换装并保存，切换会话和重启后保持；两位好友穿搭互不影响；换装不改变肤色和头发；快速打开导入面板时不会把预览写入；`friend_models.outfit` 为空时按默认穿搭显示。
- 仍未实现：独立蒙皮的完整单品网格、遮挡区域、左右袖独立遮罩、衣柜内点选衣物、AI 自主换装和抓取拉伸（见第 5 节）。

<a id="cloth"></a>
## 5. 参考 filament-lab 实现抓取、拉扯、撕裂和修复

### 5.1 可直接查阅的开源调用链

| 参考源码 | 已有做法 | 在 AiChat 的适配点 |
|---|---|---|
| [main.js](https://github.com/guishiw/filament-lab/blob/main/src/main.js) | 射线命中，抓住三角形与 UV，设置 dragPlane，指针捕获，拖动求交后传给 sim.updateTarget | 将固定人台的局部坐标改为当前人物实例、衣物和动画后三角形的坐标 |
| [physics.js](https://github.com/guishiw/filament-lab/blob/main/src/physics.js) | createStockingSim 内 beginGrab、updateTarget、stepPhysics、releaseGrab 处理局部弹性。createSkirtDrape 独立处理裙摆 | 贴身织物和宽松衣物选择不同模拟方式，不给所有衣服套用同一求解器 |
| [physics.js 中的 createTearSystem](https://github.com/guishiw/filament-lab/blob/main/src/physics.js) | 达到阈值后 stampTear 记录破损，drawLadders 生成抽丝，支持 undoLastTear 和 repairAll | 每位好友、每件衣物单独维护破损记录。避免使用全局共享画布和全局撤销栈 |
| [shaders.js](https://github.com/guishiw/filament-lab/blob/main/src/shaders.js) 与 [textiles.js](https://github.com/guishiw/filament-lab/blob/main/src/textiles.js) | 按织物完整度控制透明度和片元丢弃，结合程序化纹理体现纤维 | 保留现有皮肤与服装材质，只给指定衣物叠加损伤纹理，阴影和拾取也要识别破口 |

原项目的拉伸阈值由位移、弹性和织物参数共同决定。达到阈值后写入破口并释放抓取。移植时使用相对衣物尺寸的伸长率，先用一只袖口或围巾标定。未经适配，不可把原项目针对特定人台的距离常量直接当成通用强度。

### 5.2 建议的逐帧处理

1. 输入只更新抓取目标。先计算本帧姿势和 `vrm.update(dt)`，再读取更新后的骨骼矩阵、蒙皮锚点与胶囊碰撞体。不要让弹簧骨骼和布料系统同时控制同一批顶点。
2. 贴身衣料可用局部位移场，越靠近抓取点影响越强，沿切线拉动、法线提起。宽松衣摆可采用低分辨率三角网格和 PBD/XPBD，固定肩线、腰线等附着区，求解拉伸、弯曲、接缝和身体碰撞。
3. 以固定时间步推进模拟。参考项目使用 1/90 秒，手机可从 1/60 秒和有限子步开始评估。暂停恢复时丢弃积压时间。按权重映射回渲染网格，更新局部法线和拾取位置。受 GPU 顶点位移影响的区域需同步 CPU 拾取代理。
4. 每条边的伸长率可用 `max(0, 当前长度 / 静止长度 - 1)` 计算，忽略零长度边。仅在持续抓取且超过材料阈值时积累损伤。区分正常动作带来的预拉伸，超出部分才计入。单次手势跨阈值只触发一次破损、音效和震动。
5. 松手后解除抓取并加阻尼回弹。取消事件不新增损伤。按需更新破损贴图和阴影，最后再绘制。双人模式只对正在交互或明显摆动的衣物运行高频模拟。

### 5.3 三种效果分开验收

| 级别 | 用户看到什么 | 如何实现和复原 |
|---|---|---|
| 可逆拉扯 | 袖口被拉长、起褶，松开后自然恢复 | 只改变模拟状态，保持原网格、材质和纹理不变 |
| 局部破损 | 从命中处沿受力方向出现磨损、抽丝或破口 | 以衣物局部 UV 写入损伤遮罩和边缘纤维。保存位置、方向、尺寸、随机种子，撤销后重放。视觉破口不产生两片独立布边 |
| 实际撕开 | 接缝两侧逐渐分离，裂边随动作独立摆动 | 优先用预切网格和成对接缝约束，受力后分段解除。同步拆分渲染边界、碰撞、法线与拾取。自由切割任意三角形还需重建拓扑、UV、蒙皮和映射，单独评估 |

建议用有完整底层的外套或围巾做首个可撕样例。不能撕的材质只回弹。衣柜提供「撤销上一次」「修复当前单品」「恢复整套」。损伤按好友、衣物实例、资产版本隔离，原始 VRM 和共享纹理保持只读。**已确认（v0.9.6）**：不限制可撕破的位置，上衣、下装、鞋的任意布料表面均可抓取与撕破，不设部位或衣物白名单，不做内容过滤，允许成人向内容（由使用者自行负责）。当前仍只在本次试穿保留，换装/退出即清除；损伤持久化待后续实现。

### 5.4 已实现：袖口可逆拉伸与回弹（v0.9.3，待真机验收）

这是 5.3 节「可逆拉扯」的第一版：只改变渲染时的局部顶点位移，原网格、材质颜色与纹理保持不变，没有破损或持久化损伤。

- [portrait.js](app/src/main/assets/role/portrait.js) 的上衣着色器增加 `uGrabAnchor / uGrabOffset / uGrabRadius` 三个 uniform，在 `skinning_vertex` 之后按距锚点的 `smoothstep` 衰减叠加位移；零位移时与未抓取完全一致。
- [scene.js](app/src/main/assets/role/scene.js) 中 `pickAt()` 保留原始命中信息；`grabHandle()` 记录上衣命中三角形的索引与重心权重，`anchorLocal()` 每帧用 `SkinnedMesh.getVertexPosition()` 取蒙皮后的三角形顶点重建锚点，角色挥手、呼吸或镜头移动不会额外增加位移。
- 长按进入 `grab` 后，`updateGrab()` 把指针射线与初始锚点处正对镜头的平面求交，把世界位移经网格世界矩阵的线性部分逆变换回局部空间，并由 [cloth.js](app/src/main/assets/role/cloth.js) 的 `clampStretch()` 限制在 `MAX_STRETCH` 内。
- 松手或取消后 `stepSpring()` 以固定 1/120 秒子步做阻尼弹簧回弹，位移和速度低于 `REST_EPSILON` 时清零并解除材质约束；累计时间上限 0.05 秒，避免掉帧和回到前台后积压推进。
- 取消路径：第二根手指、`pointercancel`、`lostpointercapture`、切后台、`stageActive(false)`、换模型、恢复内置、`resetRole()` 和 WebGL 丢失都会释放抓取并清零位移；取消不补发互动事件，正常松手仍以 `gesture:"hold"`、`region:"sleeve"` 记录一次互动事件。
- 限制：仅内置人物主角的上衣袖口可抓取；没有碰撞体、没有法线更新、没有左右袖独立遮罩、没有衣物撕裂或损伤记录，抓取时也不会阻止另一只手进行视角或缩放以外的手势（第二指加入会直接取消抓取）。
- 验收建议：长按袖口进入拉伸，拖动期间按住不松手；松手后约 0.3–0.5 秒回弹到原样；抓取中挥手或转动镜头不新增位移；换装、加入伙伴、切换半屏/全屏、退后台、WebGL 丢失后没有残留约束或拖痕；另一位角色和导入模型不受影响。

### 5.5 已实现：局部视觉破口与修复（v0.9.4，待真机验收）

- 阈值：抓取位移达到最大拉伸的 85% 并持续 0.45 秒（`TEAR.THRESHOLD` / `TEAR.DWELL`）才形成一处破口；低于阈值时进度以半速回落，取消和普通动作不产生破口。单次抓取只触发一次，成型后立即释放抓取并回弹。
- 外观：破口是绑定姿态坐标里的椭圆（总长约 0.14、中心半宽约 0.022，模型局部单位）。[portrait.js](app/src/main/assets/role/portrait.js) 的上衣片元着色器按 `shirt - uTearCenter` 计算并 `discard` 碎片，边缘以 `tearNoise` 抖动并压暗；属于 5.3 的「局部破损」，不产生两片独立布边。模型已有下层 `Body_00_SKIN`，破口处可见皮肤。
- 贴合：中心取命中三角形的绑定姿态重心插值，轴线由 `bindDirection()` 用蒙皮矩阵的逆变换得到；破口随骨骼动作贴合衣料，左右袖各自独立，另一个角色实例不受影响。
- 拾取：`pickAt()` 用 [cloth.js](app/src/main/assets/role/cloth.js) 的 `tearContains()` 跳过落在破口椭圆内的命中，继续取下一条交点（通常是下层皮肤），点破口不会命中已丢弃的布料。
- 撤销与修复：衣柜面板「撤销破口」「修复上衣」调用 `window.undoTear()` / `window.repairCloth()`，只修改当前主角上衣的破口数组和 uniform 数组，不涉及好友存档与备份。
- 保留范围：遵循 5.3 的待确认建议，只在本次试穿保留。换装（`showOutfit` 键变化）、恢复内置、重新载入模型或离开舞台（WebView 销毁）都会清除破口；最多保留 `TEAR.MAX = 4` 处，超出后丢弃最早一处。
- 仍未实现：损伤遮罩持久化、真实接缝裂边、修复动画、音效/震动与 AI 回应（第 6 项）。

### 5.6 已实现：不限部位的衣物撕破（v0.9.6，待真机验收）

按已确认的业务规则，取消 v0.9.3–v0.9.5 的「仅主角上衣袖口」限制，并允许成人向展示：

- 抓取入口 [scene.js](app/src/main/assets/role/scene.js) 的 `grabbable()` 不再要求 `region === 'sleeve'`，只要求命中有原始交点的角色且 `actor.grab(hit)` 返回句柄；`actor.grab()` 按命中网格材质是否带 `userData.grab` 判断，非布料（头发、脸、皮肤）返回 null，自动回退为普通长按。
- [portrait.js](app/src/main/assets/role/portrait.js) 为内置人物的三类布料材质（`Tops_` / `Bottoms_` / `Shoes_`）统一注入抓取位移与破口着色器：上衣保留滚边/褶皱（缓存键 `knit-v5`），下装与鞋共用新的 `cloth-grab-v1`。每件衣物的破口列表独立保存在各自网格的 `userData.tears` 和材质 uniform 中，事件里的 `region` 使用实际命中部位（`body` / `leg` / `sleeve`）。
- `undoLastTear()` 按破口创建序号 `seq` 跨三件衣物撤销最近一处；`repairTears()` 清空全部衣物的破口并同步 uniform；衣柜按钮为「撤销破口」「修复衣物」。换装、换模型、恢复内置、退后台、退出舞台仍清零全部破口。
- 仍然不可抓取：导入的 VRM、演示伙伴 `guest`；仍然不改变网格、纹理、骨骼或碰撞，不持久化破口。
- 验收建议：躯干、裙摆/腿部、袖口、鞋面均可长按抓取并拉出破口；同一件衣物最多 4 处、三件最多 12 处；破口随挥手/转身贴合，点破口命中下层皮肤；撤销只回退最近一处，修复清空全部；导入模型与演示伙伴不受影响。

<a id="delivery"></a>
## 6. 建议的开发顺序与验收

| 顺序 | 首个可交付结果 | 如何判断通过 |
|---|---|---|
| 1. 多模型与好友绑定（已实现 v0.9.0，待真机验收） | 两名好友各选择不同模型，支持恢复默认 | 切换会话和重启后分别恢复。损坏、超限、缺贴图、权限失效、快速连选时保留上一个有效绑定 |
| 2. 部位和手势（已实现 v0.9.1，待真机验收） | 头发、手、袖口及背景能分别响应 | 半屏、全屏、双人、旋转、键盘改变高度后仍命中正确目标。拖动不误挥手，跨角色和中途取消不串动作 |
| 3. 单品换装（材质变体已实现 v0.9.2，待真机验收） | 内置基体上衣、下装和鞋的材质变体（见 4.3） | 预览、保存、取消、失败回滚可用；两位好友互不影响，肤色与头发不变。独立蒙皮单品网格、遮挡区域与挥手穿模检查尚未开始 |
| 4. 拉扯回弹（已实现 v0.9.3，v0.9.6 不限部位，待真机验收） | 内置人物主角任意内置衣物（上衣、下装、鞋）可局部抓取与松手（见 5.4、5.6） | 角色转头、挥手或镜头移动不额外增加位移。松手恢复，退后台、换装和换模型不残留约束；导入模型与演示伙伴不可抓取 |
| 5. 局部破损与修复（首版已实现 v0.9.4，v0.9.6 不限部位，待真机验收） | 超过阈值在任意衣物、任意部位出现沿拉力方向的视觉破口（见 5.5、5.6） | 不设部位白名单并允许成人向展示；各衣物与另一实例互不影响；破口处拾取落到下层表面；撤销与修复恢复原样。破口不持久化，无独立裂边与真实纤维 |
| 6. 真实裂边和 AI 互动（互动事件通道已实现 v0.9.5，待真机验收） | 事件进入原生校验、去重、冷却后的内存近况；真实接缝裂边与 AI 回应触发未开始 | 演示伙伴与群聊被丢弃，重复事件只接受一次。AI 触发、费用与长期记忆规则待确认；裂边独立运动尚未实现 |

第 2 项已覆盖部位拾取、轻点/抚摸/长按/空白拖动/双指缩放的判别与本地反应；「点选衣物」和衣柜编辑未实现。第 3 项已完成内置人物的材质单品换装（4.3），独立网格单品、遮挡区域和 AI 自主换装未开始。第 4 项已完成内置人物上衣袖口的可逆拉伸与回弹（5.4）。第 5 项已完成首版视觉破口与撤销/修复（5.5），没有持久化损伤、独立裂边或音效。第 6 项已完成互动事件的原生通道、校验、去重与冷却（3.2），真实接缝裂边、AI 回应触发与费用规则未开始。真机验收仍待完成。

每阶段复查 WebGL 丢失与重新进入、前后台、连续替换模型后的内存，以及单人和双人帧耗时。建议沿用小米 15 作为对照机，单人 60 FPS、双人 30 FPS 为性能目标。分别记录冷加载时间、持续帧率、低帧、功耗和发热。现有约 120 FPS 的短时读数不能外推到布料求解场景。

### 分阶段确认的业务问题

- **保存模型前**确认导入文件是复制到本地还是引用原文件，完整备份是否包含用户素材。
- **实现触摸前**确认允许的互动区域、角色拒绝后的行为、独立触摸是否触发付费 AI 调用。
- **实现衣柜前**确认手动穿搭与自主换装优先级，缺件和不兼容时如何提示。
- **实现撕裂前**确认哪些衣物允许破损、是否需要单独操作模式、是否保留损伤，以及目标是视觉破口、预设接缝还是真正的任意切割。
