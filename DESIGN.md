# AiChat 设计文档

> 一款本地优先的 AI 角色聊天 Android App，以 QQ 式「AI 好友 + 私聊」为核心体验。

| 项 | 值 |
|---|---|
| 文档版本 | v0.2 |
| 日期 | 2026-12-24 |
| 客户端 | 原生 Android / Kotlin / Jetpack Compose |
| 后端 | 无，纯本地，BYOK（用户自带 API Key） |

---

## 1. 产品定位

用户配置自己的大模型渠道，创建或挑选「AI 好友」，每个好友拥有独立人格设定，并与好友私聊。App 不自建后端，聊天数据只保存在本机。

**已确认的决策**

| # | 决策 |
|---|---|
| 1 | 模型接入：所有 OpenAI 兼容渠道 + Anthropic 原生 |
| 2 | 不需要账号登录与云同步 |
| 3 | 不接入 SillyTavern 角色卡 |
| 4 | 不上架应用商店 |
| 5 | 多模态（语音、图片）进入 v1 |
| 6 | 群聊延后，在 V1.0 版本实现 |

**设计原则**

- Provider 可插拔：新增模型渠道只需实现统一接口。
- 好友即配置：好友 = 身份 + 人格（System Prompt / 开场白 / 参数）+ 模型绑定。
- 本地离线：渠道配置、好友、会话、消息全部存储在本机。

---

## 2. 版本规划

### v0.1（MVP，第一版）——单聊

- **渠道管理**：OpenAI 兼容渠道 + Anthropic；Base URL、API Key（加密存储）、拉取/手填模型列表、测试连接。
- **AI 好友**：头像、昵称、个性签名、System Prompt、开场白、温度等参数、绑定渠道与模型；内置预设好友（通用助手、翻译、编程导师、英语陪练）。
- **私聊**：每个好友一个持久单聊；流式输出、停止生成、重新生成、编辑重发、复制、Markdown/代码块渲染。
- **消息列表**：按最近消息排序、置顶、免打扰、未读红点、左滑删除（清空记录）。
- **个人 & 设置**：个人昵称/头像；主题、字号；数据导入导出。
- **AI 好友专属能力（v0.1 只做不依赖多模态的部分）**：好友主动打招呼（可选）。

**明确不做（v0.1）**

- 群聊、@ 选择器、多好友轮流发言
- 语音输入、语音回复、图片消息
- 角色卡导入、账号同步、社交动态

### V1.0——群聊 + 多模态

- 群聊：群会话与成员管理、@ 回复、无 @ 时成员轮流发言、限流与失败隔离。
- 语音输入（系统 SpeechRecognizer）与语音回复（系统 TextToSpeech，支持按好友区分音色/语速）。
- 图片消息 + 视觉模型接入（OpenAI image_url / Anthropic image block，能力不支持时提示降级）。
- 多模态相关：拍照、相册选择、图片气泡查看、图片压缩上传。

### V2.0——探索

- 角色长期记忆（要点抽取 + 本地检索召回）。
- 每日回顾 / 主动关心式推送。
- 工具调用（可选联网搜索）。
- 更多渠道原生适配（如 Gemini 原生）。

---

## 3. 技术选型

| 领域 | 选型 |
|---|---|
| 语言 | Kotlin 2.x |
| UI | Jetpack Compose + Material 3 |
| 导航 | Navigation Compose，单 Activity |
| 架构 | MVVM + 单向数据流（StateFlow） |
| DI | Hilt |
| 数据库 | Room（Friend / Thread / Message / Provider 等） |
| 偏好 | DataStore |
| 网络 | OkHttp + kotlinx.serialization，手写 SSE 解析 |
| Markdown | compose-markdown（或 Markwon），代码块高亮与复制 |
| 图片 | Coil 3 |
| 密钥 | Android Keystore + AES-GCM |
| 异步 | Coroutines + Flow |
| SDK | minSdk 26（Android 8.0），compileSdk 36 |

---

## 4. 分层架构

```
app/
├─ data/
│  ├─ local/        Room Entity、DAO、Converters、Database
│  ├─ datastore/    设置；API Key 的安全存储
│  ├─ remote/       LlmClient 接口、OpenAiCompatClient、AnthropicClient、SseParser
│  └─ repository/   FriendRepository、ThreadRepository、MessageRepository、ProviderRepository
├─ domain/
│  ├─ model/        Friend、Thread、Message、ProviderConfig、ChatRequest、StreamEvent、PromptContext
│  └─ usecase/      BuildContext、SendMessage、GenerateTitle、SummarizeThread、GreetFromFriend
├─ ui/
│  ├─ messages/     消息列表（会话入口）
│  ├─ friends/      通讯录 + 好友资料/编辑
│  ├─ chat/         私聊页（V1.0 扩展为群聊）
│  ├─ me/           我（渠道管理、设置、导入导出）
│  ├─ group/        群聊编排与设置（V1.0）
│  └─ theme/
└─ di/
```

MVP 单模块起步；规模变大后拆 `:core:network`、`:core:database`。

---

## 5. 模型接入抽象

```kotlin
interface LlmClient {
    fun stream(request: ChatRequest): Flow<StreamEvent>
}

sealed interface StreamEvent {
    data class ContentDelta(val text: String) : StreamEvent
    data class ReasoningDelta(val text: String) : StreamEvent  // 如 DeepSeek R1 / 思考过程
    data class Usage(val promptTokens: Int, val completionTokens: Int) : StreamEvent
    data class Done(val finishReason: String?) : StreamEvent
    data class Failed(val code: Int?, val message: String) : StreamEvent
}
```

- **OpenAiCompatClient**：`POST {baseUrl}/chat/completions`，`stream: true`，Bearer 鉴权；解析 `data:` 行与 `[DONE]`；`content` / `reasoning_content` 增量。覆盖 OpenAI、DeepSeek、通义、Kimi、智谱、OpenRouter、Ollama 等。
- **AnthropicClient**：`POST /v1/messages`，`x-api-key` + `anthropic-version`，`system` 为独立字段，解析 `content_block_delta` / `message_delta` 等事件。
- **Gemini**：走 OpenAI 兼容端点（`generativelanguage.googleapis.com/v1beta/openai/`），不单独实现原生客户端。
- 参数差异由各渠道裁剪：不支持的参数（penalty、reasoning、max_tokens 字段名等）忽略。

**多模态消息内容块（V1.0）**：请求内容抽象为 `ContentPart`（Text / Image），由各 client 转换为对应协议格式。

---

## 6. 数据模型

### Friend（AI 好友 = 角色）

```kotlin
@Entity
data class Friend(
    @PrimaryKey val id: String,
    val name: String,
    val avatar: String,          // emoji / 色块 / 本地图片
    val signature: String,       // 个性签名
    val status: String = "online", // 在线状态，v0.1 固定为在线（装饰性）
    val systemPrompt: String,
    val greeting: String,        // 开场白
    val paramsJson: String,      // temperature / topP / maxTokens 等
    val providerId: String?,     // 绑定的渠道
    val model: String?,          // 绑定的模型
    val isBuiltin: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)
```

### Thread（会话；v0.1 仅 PRIVATE）

```kotlin
@Entity
data class Thread(
    @PrimaryKey val id: String,
    val type: String,            // PRIVATE（v0.1 仅此），V1.0 增加 GROUP
    val friendId: String?,       // 私聊线程的好友
    val title: String?,          // 群聊标题（V1.0 使用）
    val lastMessagePreview: String?,
    val lastMessageAt: Long,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val unreadCount: Int = 0,    // 由消息写入/已读时维护，不每次重算
    val summary: String?,        // 早期对话摘要（上下文过长时生成）
    val createdAt: Long
)
```

- 私聊：创建好友时自动生成唯一 Thread（`type=PRIVATE`，`friendId=friend.id`）。
- 群聊（V1.0）：`type=GROUP`，成员通过 `ThreadMember(threadId, friendId, sortOrder)` 关联；群聊有 `title`。

### Message

```kotlin
@Entity
data class Message(
    @PrimaryKey val id: String,
    val threadId: String,
    val senderType: String,      // USER / FRIEND / SYSTEM
    val senderFriendId: String?, // FRIEND 时指向好友；USER 时为 null（V1.0 群聊区分发言人）
    val contentType: String = "TEXT", // TEXT（V1.0 增加 IMAGE / MIXED）
    val content: String,
    val attachmentsJson: String?, // V1.0 图片等附件
    val reasoningContent: String?,
    val status: String,          // STREAMING / COMPLETE / STOPPED / ERROR
    val model: String?,
    val errorMessage: String?,
    val promptTokens: Int?,
    val completionTokens: Int?,
    val createdAt: Long
)
```

### ProviderConfig

```kotlin
@Entity
data class ProviderConfig(
    @PrimaryKey val id: String,
    val type: String,            // OPENAI_COMPAT / ANTHROPIC
    val name: String,
    val baseUrl: String,
    val modelIdsJson: String,    // 已拉取或手填的模型列表
    val defaultModel: String?,
    val isEnabled: Boolean = true
)
```

**API Key 不进数据库**：Keystore 生成 AES-GCM 密钥加密后存入 DataStore，数据库只保存引用 key（如 `provider_api_key_<id>`）。

---

## 7. Prompt 组装

```
[system]   全局用户设定（昵称、人称、输出语言）+ 好友 System Prompt
[few-shot] 示例对话（如有）
[history]  裁剪后的历史消息（含 summary 压缩段）
[user]     当前用户输入
```

- 开场白 `greeting` 作为会话的第一条 FRIEND 消息写入，用户可见；构建上下文时按需带入。
- 好友回复中可替换变量：`{{char}}` → 好友昵称，`{{user}}` → 用户昵称。

---

## 8. 上下文裁剪与摘要

- **Token 估算**：v0.1 用启发式（英文约 4 字符 ≈ 1 token，中文约 1 字 ≈ 1 token），为输出预留 `maxTokens`；V1.0 视情况接入精确计数。
- **裁剪**：始终保留 system；history 超出上限（字符数 / 轮数）时从最旧的消息裁剪。
- **摘要**：对话很长时，将早期消息交给模型压缩成摘要存入 `Thread.summary`，后续请求用摘要代替原文。
- **说明**：私聊是持久单会话，消息无限增长，因此裁剪与摘要是 v0.1 必需能力，不能推迟。

---

## 9. 流式聊天流程

1. 校验好友绑定的渠道与模型；写入 USER 消息，写入 STREAMING 状态的 FRIEND 消息。
2. 组装上下文，调用 `LlmClient.stream()`。
3. 增量以 30–50ms 节流批量更新 UI；数据库在结束或长间隔时落盘。
4. `Done` → 标记 COMPLETE，记录 token 用量；若为首条用户消息，生成会话标题（截取前 20 字或小模型生成）。
5. 用户停止 → 取消 Job，保留已生成内容，状态 STOPPED。
6. 失败（401 / 429 / 超时 / 网络）→ 状态 ERROR，保留已生成内容，展示原因并提供重试。
7. 生成 Job 由 ViewModel 持有；退到后台在进程内继续，进程被回收则该条消息保持未完成状态、可重试。

---

## 10. 页面结构（QQ 式三标签）

底部导航：**消息** / **通讯录** / **我**

- **消息**：会话列表。头像、昵称、最后消息摘要、时间、未读红点、置顶/免打扰标识；左滑可删除（清空聊天记录）。
- **通讯录**：AI 好友列表（头像、昵称、个性签名）；顶部「添加 AI 好友」入口：选内置预设或自定义创建。点击好友进入资料页（查看/编辑设定）。
- **私聊页**：顶栏显示好友名与当前模型标签（点击可切换模型）；消息气泡渲染 Markdown/代码块（复制）；长按消息：复制、编辑（仅用户消息）、删除、重新生成、朗读；底部多行输入框 + 发送/停止按钮；空状态显示开场白。
- **我**：个人昵称/头像；模型渠道管理（新增/编辑/测试连接/模型列表）；设置（主题、字号）；数据导入导出。

---

## 11. 群聊设计（V1.0）

**入口**：通讯录或消息页新建群聊，选择两个及以上 AI 好友并设群名。

**发言规则**

- **@ 谁谁回复**：输入框提供 @ 选择器；被 @ 的好友按顺序回复。
- **不 @ 时**：按成员顺序轮流发言，每人每轮最多一条，用户发新消息后开启新一轮。
- 仅响应用户消息，好友之间不自动接话，避免无限对话。

**上下文组装（为好友 A 生成回复）**

- system = A 的人设 + 「你在群聊中，其他成员和用户的消息会以 `[昵称] 内容` 的格式出现」
- 历史中 A 自己的消息为 assistant 角色；其余消息（用户和其他好友）为 user，并带昵称前缀。
- Anthropic 要求 user/assistant 严格交替：连续的多条他人消息合并为一条 user 消息。

**防失控与失败隔离**

- 每轮回复人数上限可配置，默认全员各一次。
- 按顺序流式生成，后发言者能看到前面好友刚说的话。
- 群聊里每个好友可使用各自绑定的模型；单个好友出错只标记该条消息并支持重试，不打断整轮。
- 气泡带对应好友头像与昵称；群设置可查看本轮消耗（赚取 tokens 与模型标签）。

**实现要点**

- 抽出独立的 `GroupReplyOrchestrator` 负责轮次编排、角色交替合并、取消整轮，并配套单元测试。
- 群聊每轮调用 N 次模型，成本显著高于私聊，界面应有清晰提示。

---

## 12. 多模态设计（V1.0）

- **语音输入**：长按「按住说话」调用系统 `SpeechRecognizer` 转文字后发送；识别失败回退键盘输入。
- **语音回复**：系统 `TextToSpeech` 朗读 AI 回复；可按好友设置音色/语速，长按消息「朗读」。
- **图片消息**：相册选择或拍照，压缩后发送；气泡显示缩略图，点击查看大图。
- **模型能力**：发给模型时转换为 OpenAI 的 `image_url` 内容块或 Anthropic 的 image block；当前模型不支持视觉时提示降级（仅发文字或提示切换模型）。

---

## 13. 安全与隐私

- API Key：Keystore 生成 AES-GCM 密钥，密文存 DataStore/数据库，不写日志，不明文导出。
- 默认只允许 HTTPS；本地 Ollama 等 `http://` 地址通过白名单开关放行。
- 无自建后端，聊天记录仅存本机；可提供聊天页防截屏开关。
- 导出备份默认排除 API Key。

---

## 14. 测试与里程碑

**测试**
- 单元测试：SSE 解析、上下文裁剪、Prompt 组装、参数裁剪、GroupReplyOrchestrator（V1.0）。
- MockWebServer 模拟各渠道流式响应。
- Compose UI 测试：发送、停止、重试路径。

**里程碑**

| 阶段 | 内容 | 对应版本 |
|---|---|---|
| M1 | 工程骨架、主题、三标签导航；渠道 CRUD、API Key 加密、OpenAI 兼容流式客户端 | v0.1 |
| M2 | AI 好友 CRUD 与内置预设、私聊页流式输出、消息列表（置顶/免打扰/未读） | v0.1 |
| M3 | Anthropic 客户端、停止/重新生成/编辑、Markdown 渲染、上下文裁剪与摘要、标题生成 | v0.1 |
| M4 | 设置、数据导入导出、打磨与发布 | v0.1 |
| M5 | 群聊：群会话、@、轮流发言、GroupReplyOrchestrator、失败隔离 | V1.0 |
| M6 | 语音输入/回复、图片消息与视觉模型接入 | V1.0 |

---

## 15. 后续考虑 / 风险

- 私聊持久单会话导致上下文无限增长：裁剪与摘要是必需能力。
- 语音识别依赖系统服务，各厂商 ROM 表现不一致，必须准备降级路径。
- 群聊编排复杂度高（角色交替、连续同角色消息合并、整轮取消），需单独模块与测试。
- 主动打招呼（打开 App 或定时让好友先发一条）可作为提升陪伴感的轻量特性，视节奏安排。
