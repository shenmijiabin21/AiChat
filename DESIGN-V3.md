# AiChat 第三版设计 · 3D 虚拟好友与生活空间

开发入口见[3D 角色接入与服装交互开发指南](ROLE-3D-GUIDE.md)。可直接查阅[添加模型及绑定好友](ROLE-3D-GUIDE.md#models)、[触摸与 AI 回应](ROLE-3D-GUIDE.md#gesture)、[换装](ROLE-3D-GUIDE.md#wardrobe)、[拉扯、撕裂与修复](ROLE-3D-GUIDE.md#cloth)。

本文延伸[第二版设计](DESIGN-V2.md)的 P7～P9、P11、P12，沿用原有好友身份和对话。V3 指文档版次。第一阶段技术原型已获批准，具体范围见第 8 节。

## 1. 从聊天进入好友的生活

设想用户打开林晚的私聊。在半屏模式里，她坐在窗边看书。用户点她的肩膀，她先抬头，再根据性格和当下情绪决定是否说话。用户展开全屏，语音朗读继续，字幕保留。进入房间后，用户可以移动椅子，邀请另一位好友来访。回到文字聊天，仍能接着刚才的话题聊。

### 已确认的长期范围

| 使用场景 | 需要支持的体验 |
|---|---|
| 创建好友 | 二次元 3D，内置多个角色、可编辑基础模型、外部 VRM 导入。支持五官、体型、肤色、发型、服装和配饰定制 |
| 与好友交流 | 传统聊天、半屏角色、全屏叠加聊天、独立好友空间。表情、注视、骨骼动作、语音口型联动 |
| 触摸与回应 | 点击、长按、抚摸、拖动，头发、衣物和身体产生动态反馈。性格、情绪、关系和互动历史影响回应，好友可以主动互动 |
| 管理衣柜 | 上下装、鞋袜、配饰独立搭配，支持颜色、纹理、面料、布料物理和 AI 搭配。好友可根据天气、时间和活动换装 |
| 生活与装修 | 自由移动镜头、摆放家具、寻路及使用家具。现实时间驱动作息，离线期间也能形成可在下次聊天分享的新经历 |
| 多人社交 | 邀请来访、多人活动、公共空间、好友之间的关系与记忆，群聊可对应多人场景 |
| 获取资源 | 基础人物和房间随包提供。扩展资源按需下载、缓存、删除，支持本地导入。优先免费资源，结合 AI 生成，必要时再评估购买 |

## 2. 现有基础与改动边界

当前源码为 [Android v0.9.6](app/build.gradle.kts)，最低 API 26、目标 API 36，采用 Kotlin、Compose、Room、Hilt。[数据库](app/src/main/java/com/aichat/app/data/local/AiChatDatabase.kt)版本 14，[完整备份](app/src/main/java/com/aichat/app/data/local/BackupModels.kt)版本 10，[好友配置包](app/src/main/java/com/aichat/app/data/repository/FriendConfigCodec.kt)版本 4。第二版第 5.6 节已记录 P6 实现，后续规划按源码核对，避免重复建设。

| 现有位置 | 建议如何衔接 |
|---|---|
| [MainActivity](app/src/main/java/com/aichat/app/MainActivity.kt)、[ChatScreen](app/src/main/java/com/aichat/app/ui/chat/ChatScreen.kt) | 维持 Compose 导航与原生输入框。半屏和全屏共用场景，列表只显示头像。检查软键盘、系统返回、横竖屏恢复和手势冲突 |
| [FriendEntity](app/src/main/java/com/aichat/app/data/local/FriendEntity.kt)、[好友编辑](app/src/main/java/com/aichat/app/ui/contacts/FriendEditScreen.kt) | 通过好友 ID 关联形象和衣柜，保留 avatar 与人设。旧好友无需先配置模型即可继续聊天 |
| [ChatViewModel](app/src/main/java/com/aichat/app/ui/chat/ChatViewModel.kt)、[系统朗读](app/src/main/java/com/aichat/app/data/voice/SystemTtsProvider.kt) | 使用 isGenerating、streamingMessageId、isSpeaking 区分等待、输出、朗读。现有 onStart 为空，首期只能做近似开合嘴，精细口型需要额外时序数据 |
| 第二版关系、生活和共享世界规划 | 同一好友只维护一份关系和生活记录，场景读取可见事件。将来持久化时同步评估 Room 迁移、备份恢复、角色导入导出 |

## 3. 引擎选型

**建议先验证 Three.js + three-vrm + Android WebView。Godot 作为备选。** 优先验证最难同时满足的三个条件，即原生半屏聊天、运行时换入用户模型、两名好友在带家具的房间中稳定活动。仅展示一名静止人物无法证明长期方案可用。

| 方案 | 实际依据与代价 | 决策 |
|---|---|---|
| Three.js | Compose 可通过 AndroidView 承载本地网页。[three-vrm](https://github.com/pixiv/three-vrm)提供 GLTFLoader 插件。[WebGLRenderer](https://threejs.org/docs/pages/WebGLRenderer.html)从 r163 起要求 WebGL 2。需要自建家具交互、寻路衔接、动作调度和资源释放 | 首选验证。Android 版本无法保证 WebGL 2 可用，启动时检测并处理上下文丢失 |
| Godot | [Android 官方嵌入示例](https://docs.godotengine.org/en/stable/tutorials/platform/android/embedding_in_android_projects.html)支持 GodotHost 和 GodotFragment，每进程限一个引擎实例。现有入口继承 ComponentActivity，照搬 Fragment 示例要调整宿主或另选托管方式。[社区 VRM 插件](https://github.com/V-Sekai/godot-vrm)列出 0.x 和 1.0 导入能力，仍需验证导出到 Android 后动态加载外部文件 | 若多人房间性能或场景工具成本成为瓶颈，用同一组素材对比。重点看导航、动画树、生命周期和插件兼容 |
| Unity | [UniVRM](https://github.com/vrm-c/UniVRM)支持运行时加载和 Android。[Unity 6 官方说明](https://docs.unity3d.com/6000.0/Documentation/Manual/UnityasaLibrary.html)列明常规 Android 嵌入仅支持全屏渲染，Unity Industry 条件另计 | 暂不优先。全屏内模拟半屏布局会增加原生聊天叠层、输入和维护成本 |

选型验证期间只维护一条主实现路径。若 WebView 方案经画质调整仍无法满足约定机型上的双人场景目标，再比较 Godot。没有实测依据前不承诺帧率、安装体积或功耗。

### filament-lab 的复用范围

- [anatomy.js](https://github.com/guishiw/filament-lab/blob/main/src/anatomy.js)将人台顶端设在肚脐上方，完整角色另用 VRM。保留其参数调整和几何适配思路。
- [main.js](https://github.com/guishiw/filament-lab/blob/main/src/main.js)中的射线拾取、拖动平面、镜头控制可局部改写。优先让触摸命中随骨骼移动的简化碰撞体。
- [材质](https://github.com/guishiw/filament-lab/blob/main/src/shaders.js)和[物理](https://github.com/guishiw/filament-lab/blob/main/src/physics.js)按需移植。二次元角色先保留原模型着色，服装改用随骨骼更新的碰撞体，单独验证坐姿、转身、走动时的穿模。原项目固定人台上的 90 Hz 模拟不能据此推算移动端多人性能。
- AI 穿搭沿用 AiChat 的服务商配置，仅允许选择已安装且兼容的单品和参数。复用代码时保留 [MIT 许可及版权声明](https://github.com/guishiw/filament-lab/blob/main/LICENSE)。模型、动作和贴图另核授权。

## 4. 交互和数据流建议

1. Kotlin 负责好友身份、消息、AI 调用、TTS、权限和持久化。渲染层负责姿态、物理、场景和命中检测。让渲染层只接收好友标识、资源引用、状态和动作参数，密钥与完整私聊留在原生端。
2. 点击先给本地视线或动作反馈。连续抚摸合并为一次互动，拖动分为镜头、角色互动、装修三种用途。消息滚动和输入优先由原生界面处理。用户取消手势后立即停止反馈。
3. AI 可以从角色支持的表情和动作中选择回应，也可以不说话。对同一轮回复复用既有请求，独立触摸是否调用模型及预算另定。动作缺失、控制字段异常或离线时保留聊天和本地动作，避免控制字段进入流式正文或干扰已有卡片。
4. 消息生成时显示思考动作，朗读期间按发言好友驱动口型。停止、切换话题或朗读失败时清除旧动作。多人场景以好友 ID 和消息 ID 匹配发言人，避免所有角色一起开口。
5. 半屏切全屏保留话题、消息位置和播放进度。进入后台暂停渲染和物理，恢复时重新读取场景快照。设备不支持、模型缺失或渲染进程退出时回退到头像，允许重试。
6. 离线生活按上次结算时间与当前时间分段推算，记录事件标识避免重复。长时间离线只生成重要摘要，时钟回拨不重复记账。天气缺失时用时间和活动搭配，天气来源另定。
7. 家具提供占用范围、可达位置和动作锚点。移动家具后更新路径，座位被占或道路阻断时重选位置。多人只共享在场可见事件，私聊和个人记忆继续遵守第二版授权规则。主动消息沿用频率、费用和免打扰设置。

## 5. 模型、衣柜与按需资源

**可编辑程度由模型资产决定。** 内置基础角色应具备统一骨架、体型变形参数、服装插槽和配套蒙皮。第三方 VRM 导入后读取实际可用的表情、骨骼和变形项。对于衣服与身体合并的模型，保留原装造型并说明可用功能。跨体型换装需要专门适配，不能仅靠 VRM 格式保证。

| 资源 | 建议来源与处理 |
|---|---|
| 随包基础内容 | 一套可离线展示的基础人物、房间、待机动作和必要材质。长期补充多个内置好友。逐项记录作者、来源、许可、修改和再分发条件 |
| 扩展内容 | 按人物、服装、动作、家具、场景分包。清单记录 ID、版本、下载大小、依赖、兼容骨架和完整性摘要。下载中断保留旧版，校验成功再切换 |
| 本地导入 | 通过系统文件选择器读取，先预览和检查模型大小、纹理、骨骼、授权信息，再绑定好友。导入失败保留原形象。只解析数据，拒绝资源中的可执行脚本和外部请求 |
| AI 与付费资源 | AI 优先生成纹理、搭配参数和设计参考。完整模型仍需检查拓扑、蒙皮与动作。确有缺口再列出采购价格和分发权，单独确认后购买 |
| 缓存与迁移 | 按资源 ID 去重，删除时提示受影响好友，共用资源保留引用。建议备份保存搭配和版本引用，恢复缺失项时提供重新下载或重新导入。用户原始文件与可清理缓存分开管理 |

网页渲染方案按 [Android 本地内容指南](https://developer.android.google.cn/develop/ui/views/layout/webapps/load-local-content)使用 WebViewAssetLoader 映射受控本地资源。下载由原生层管理，渲染页不加载远程脚本。扩展包托管位置和网络策略待定。

## 6. 分阶段交付与验收建议

| 阶段 | 范围 | 验收方式 |
|---|---|---|
| 技术验证 | 一名内置角色、一份外部 VRM、一间简化房间、第二名角色。只验证集成和性能 | 飞行模式加载基础场景。反复切换半屏、全屏、键盘和后台，确认消息与语音连续。记录单人及双人帧耗时、内存峰值、发热、包体增量和加载时间 |
| 单人聊天 | 好友绑定、点击与抚摸、待机和表情、近似口型、静态回退 | 两名好友轮流进入私聊，形象不串用。生成中断、朗读失败、模型损坏后仍可发送和查看消息 |
| 形象与资源 | 基础模型编辑、服装组合、材质、下载和导入 | 换装后重启可恢复。试验不兼容衣物、下载中断、空间不足、删除共享资源和跨设备恢复 |
| 生活空间 | 装修、寻路、作息、换装、情绪与离线事件 | 移动椅子后好友能重新找座位。跨天重进只结算一次。无天气数据或网络时仍能活动 |
| 多人世界 | 邀请、群聊、公共空间、好友关系 | 验证发言人、座位分配、离场与重进。核对每名好友实际收到的上下文，确认私聊未被传播 |

阶段顺序可调整。技术验证不要求先开发完整衣柜、关系数据库、资源商城或后台模拟服务。

## 7. 仍需决定

- 技术验证所用的 Android 设备、最低流畅度和可接受的画质降级范围。
- 第三方模型缺少换装或捏脸能力时，是否接受按实际能力提供局部功能。
- 独立触摸和离线事件可使用的模型调用预算、天气来源、资源托管和本地导入文件备份规则。对应阶段前再确认。

## 8. 第一阶段原型实现记录

从私聊右上角「更多 → 3D 角色体验」进入。[聊天界面](app/src/main/java/com/aichat/app/ui/chat/ChatScreen.kt)保留原生输入栏，半屏显示消息列表，全屏显示最新消息字幕。返回键依次退到半屏和普通聊天。

- [RoleStage](app/src/main/java/com/aichat/app/ui/chat/RoleStage.kt)使用原生 WebViewClient 按路径白名单提供本地资源，未增加 Gradle 依赖。WebView 需要支持 WebGL 2 和 ES 模块导入映射。应用退到后台暂停绘制，关闭角色释放 WebView。
- [房间](app/src/main/assets/role/studio.js)由原创几何体组合，人物已升级为第 9 节的 VRM。滑动改变视线，轻点命中的角色挥手。右上角「加入伙伴」增加第二个内置角色，左上角显示渲染帧率。伙伴仅用于观察双人渲染开销，不读取其他好友数据。
- [场景脚本](app/src/main/assets/role/scene.js)支持加载内嵌贴图的二进制 VRM，单文件上限 32 MiB。按模型已有骨骼和表情驱动；第 10 节起导入模型会按好友保存，渲染层确认首帧后才提交绑定。「内置」可恢复原角色。
- [本地依赖](app/src/main/assets/role/vendor)来自 npm 的 three 0.174.0（核心、WebGL 渲染器、GLTFLoader 和 BufferGeometryUtils）及 @pixiv/three-vrm 3.4.2，附各自 MIT 许可。本阶段未移植 filament-lab 服装物理或引入付费素材。

小米 15（Android 17）上已验证半屏与全屏切换。WebView 按 Android 实测尺寸设置画布的 CSS 宽高，避免页面百分比高度为零时有帧率却无画面。

## 9. 默认人物和渲染升级

- 默认加载 [pixiv 内置人物](app/src/main/assets/role/portrait.vrm)，约 10.3 MiB。原文件保留 VRM 1.0 授权元数据，见[来源与许可](app/src/main/assets/role/portrait-LICENSE.txt)。已删除旧几何角色、模式切换入口和备用画布。仅使用 WebGL 2 渲染 VRM，内置文件加载失败时可点击「内置」重试。用户导入的 VRM 沿用各自的材质和头部比例。
- [人物材质](app/src/main/assets/role/portrait.js)按内置模型的材质名区分头发、皮肤和衣料，使用 Three.js 标准材质的 GGX 高光、法线贴图、皮肤局部明暗、织纹凹凸和脚下接触阴影。沿用眼部和嘴部的原始绘制方式。衣摆褶皱是着色效果，尚无实时布料解算。
- 半屏优先近景，全屏展示全身。伙伴按需加载同一模型的独立实例，使用不同发色和服装配色。两人分别向画面外侧抬手。轻触人物时微笑挥手，滑动时头部和视线跟随。
- 小米 15 调试版实测单人、双人、挥手、滑动和返回单人。页面短时读数约 120 FPS。该读数统计渲染循环，未测长时间功耗或稳定帧率。

## 10. 后续开发路线

1. ~~先分开模型资源与好友实例。~~ **已实现（v0.9.0，待真机验收）**：新增 `friend_models` 表（[RoleModelBindingEntity.kt](app/src/main/java/com/aichat/app/data/local/RoleModelBindingEntity.kt)）；模型文件经 [RoleModelValidator](app/src/main/java/com/aichat/app/data/rolemodel/RoleModelValidator.kt) 结构校验后复制到 `filesDir/role_models/`；[RoleModelRepository](app/src/main/java/com/aichat/app/data/repository/RoleModelRepository.kt) 维护绑定与引用计数；好友编辑页「3D 形象」和 3D 舞台「导入 VRM / 内置」均可保存，失败保留原绑定；删除好友、恢复内置或替换模型时仅清理无人引用的文件。备份升至 v9（含 ZIP 内 `role_models/` 文件与包内校验），单角色配置包 v4 只导出引用。伙伴仍是同一内置模型的演示实例，不读取其他好友资料。
2. ~~将全身点击扩展到按角色和部位拾取，区分轻点、抚摸、抓取、镜头和衣柜编辑。动作先在本地响应，按权限决定是否交给 AI。~~ **已实现手势与本地回应（v0.9.1，待真机验收）**：新增 [gesture.js](app/src/main/assets/role/gesture.js) 存放轻点、抚摸、长按和双指缩放的阈值判断；[scene.js](app/src/main/assets/role/scene.js) 按手指保存独立状态，按下时用材质名与蒙皮权重识别头发、脸、手、袖口、身体、腿和背景，累计路径超过 14 CSS 像素进入抚摸，按住 450ms 进入长按，按下与抬起为同一角色同一部位、路径和时长受限才构成轻点；空白拖动旋转视角、双指缩放、双击空白复位，第二根手指、取消、切后台、换模型和 WebGL 丢失时结束手势且不串动作。本地动作已按部位区分（头发、脸、手、袖口、身体），并通过 `window.__roleInteractionQueue` 暂存最近 32 条互动事件。长按目前仅本地回应，不锁定衣物也不产生拉伸；衣柜编辑与真实衣物抓取留给第 3 项，互动事件也尚未传入 `ChatViewModel` 或触发模型请求。
3. **已完成第一阶段（v0.9.2，待真机验收）**：内置人物的上衣、下装和鞋按材质做单品变体（[wardrobe.js](app/src/main/assets/role/wardrobe.js)、[RoleOutfit.kt](app/src/main/java/com/aichat/app/data/rolemodel/RoleOutfit.kt)），舞台「衣柜」支持即时预览、保存、取消和失败回滚；穿搭键按好友存入 Room v14 的 `friend_models.outfit`，换模型或恢复内置都不清空；完整备份 v10 携带 `outfit`，没有模型引用时也能恢复。导入 VRM 与演示伙伴保留原装。独立蒙皮单品网格、遮挡区域以及破损和修复仍未开始；衣摆明暗变化只影响外观，纹理破口与真实接缝分离分别验收。
4. **已完成（v0.9.3，待真机验收）**：内置人物上衣袖口的长按抓取、可逆局部拉伸与松手阻尼回弹（[cloth.js](app/src/main/assets/role/cloth.js)、[portrait.js](app/src/main/assets/role/portrait.js)、[scene.js](app/src/main/assets/role/scene.js)）。位移在蒙皮后的顶点着色器里按锚点半径衰减叠加，锚点用命中三角形重心权重与 `SkinnedMesh.getVertexPosition()` 每帧重建；第二指、取消、退后台、换装、换模型和 WebGL 丢失都会释放约束。没有碰撞体、法线更新或 AI 联动；导入模型与演示伙伴不可抓取。破损与修复见下一项。
5. **已完成首版（v0.9.4，待真机验收）**：拉伸达到 85% 并持续 0.45 秒后，在衣物绑定姿态坐标写入一处沿拉力方向的椭圆破口（[portrait.js](app/src/main/assets/role/portrait.js) 片元着色器 `discard` 并压暗边缘，[scene.js](app/src/main/assets/role/scene.js) 的 `formTear()` 记录中心与轴线）；`pickAt()` 用 `tearContains()` 跳过破口；衣柜「撤销破口」「修复衣物」可恢复。只在本次试穿保留，换装、换模型或离开舞台即清零；没有持久化损伤、独立裂边、修复动画或音效。
6. **已完成（v0.9.6，待真机验收）**：取消「仅主角上衣袖口」限制——内置人物主角的上衣、下装、鞋任意布料表面均可长按抓取并撕破，不设部位或衣物白名单、不做内容过滤，允许成人向展示（由使用者自行负责）。三类布料材质统一注入抓取位移与破口着色器，事件使用实际命中部位；每件最多 4 处、合计最多 12 处；撤销按创建序号跨衣物回退最近一处，修复清空全部。导入 VRM 与演示伙伴仍不可抓取。
7. **事件通道已完成（v0.9.5，待真机验收）**：网页互动事件通过同源 `fetch('./__role/interaction?d=…')` 上报，由 [RoleStage.kt](app/src/main/java/com/aichat/app/ui/chat/RoleStage.kt) 的 `StageClient` 拦截并校验格式与会话号（页面就绪时下发 `window.setStageSession`）；[RoleInteractionProtocol.kt](app/src/main/java/com/aichat/app/domain/role/RoleInteractionProtocol.kt) 做字段白名单/范围校验与 `RoleInteractionGate`（好友 + 会话 + eventId 去重、4 秒冷却），[ChatViewModel](app/src/main/java/com/aichat/app/ui/chat/ChatViewModel.kt) 只把当前私聊好友的 `lead` 事件记入 `ChatUiState.recentRoleInteractions`（最多 8 条，仅内存）。演示伙伴与群聊被丢弃；不写数据库/长期记忆、不触发模型请求、不计费，离线不影响本地反馈。真实接缝裂边、AI 回应触发及费用/冷却/长期记忆规则仍未开始或待确认。
8. 每步的资产要求、代码入口、异常处理和[验收用例](ROLE-3D-GUIDE.md#delivery)集中维护在开发指南中。第 1～7 项已更新实现记录；真实接缝裂边与 AI 回应触发仍未开始。
