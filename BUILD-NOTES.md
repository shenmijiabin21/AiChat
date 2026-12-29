# 构建踩坑记录

> 记录 M1（v0.1 工程骨架）首次搭建与构建过程中遇到的问题、根因和当前处理方式，避免后续重复踩坑。
> 环境：Windows 11，JDK 17（`D:\sandbox\bettergi-verify\jdk\jdk-17.0.21.1+2`），Android SDK 36.1（`D:\sandbox\bettergi-verify\android-sdk`），Gradle 9.2.1，AGP 9.0.1，Kotlin 2.2.10。

---

## 1. 工具链位置与构建命令

本机默认 `JAVA_HOME` 是 JDK 8，且没有全局 Android SDK。可用的工具链在 `D:\sandbox\bettergi-verify`：

| 工具 | 路径 |
|---|---|
| JDK 17 | `D:\sandbox\bettergi-verify\jdk\jdk-17.0.21.1+2` |
| Android SDK（platform 36.1、build-tools 36.x） | `D:\sandbox\bettergi-verify\android-sdk` |
| Gradle 9.2.1 | `D:\sandbox\bettergi-verify\gradle\gradle-9.2.1` |
| Gradle 缓存（含 AGP 9.0.1） | `D:\sandbox\bettergi-verify\gradle-home` |

构建前需要设置环境变量（也可以把 `local.properties` 里的 `sdk.dir` 改成本机 SDK）：

```powershell
$env:JAVA_HOME='D:\sandbox\bettergi-verify\jdk\jdk-17.0.21.1+2'
$env:ANDROID_HOME='D:\sandbox\bettergi-verify\android-sdk'
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:GRADLE_USER_HOME='D:\sandbox\bettergi-verify\gradle-home'
& 'D:\sandbox\bettergi-verify\gradle\gradle-9.2.1\bin\gradle.bat' --no-daemon :app:assembleDebug :app:testDebugUnitTest
```

> 说明：`gradlew` 使用 `gradle-wrapper.properties` 里指定的 Gradle 9.2.1，首次下载 `gradle-9.2.1-bin.zip` 会走 `services.gradle.org`，本次因 10s 连接超时失败，所以直接使用沙箱里的本地 Gradle 9.2.1。网络改善后 `gradlew` 应可正常使用。

---

## 2. AGP 9.0 内置 Kotlin

- **不要再应用 `org.jetbrains.kotlin.android` 插件**。AGP 9.0 默认启用内置 Kotlin，再应用该插件会报 `Cannot add extension with name 'kotlin'` / `The 'org.jetbrains.kotlin.android' plugin is no longer required for Kotlin support since AGP 9.0`。
- Compose 编译器插件 `org.jetbrains.kotlin.plugin.compose` 版本需与 Kotlin 对齐（本次 2.2.10）。
- **KSP 2.2.x 仍通过 `kotlin.sourceSets` 注册生成目录**，AGP 9 默认禁止，报：
  `Using kotlin.sourceSets DSL to add Kotlin sources is not allowed with built-in Kotlin`。
  已在 [gradle.properties](gradle.properties) 加：
  ```properties
  android.disallowKotlinSourceSets=false
  ```
  等 KSP 2.3.x 完全适配后可移除。

---

## 3. 依赖版本必须降级以匹配 compileSdk 36.1

工具链是 **AGP 9.0.1 / compileSdk 36.1**，但许多库的最新版要求 compileSdk 37 或 AGP 9.1+，会报 `Dependency 'x' requires ... compile against version 37` / `requires Android Gradle plugin 9.1.0 or higher`。

当前已验证可用的版本（见 [gradle/libs.versions.toml](gradle/libs.versions.toml)）：

| 库 | 当前版本 | 备注 |
|---|---|---|
| core-ktx | 1.18.0 | 1.19+ 要 37 |
| activity-compose | 1.12.4 | 1.13.1 也可（36） |
| lifecycle | 2.10.0 | 2.11 要 37 |
| navigation-compose | 2.9.8 | 2.10 要 37 |
| compose-bom | 2026.06.01 | 对应 ui 1.11.4 / material3 1.4.0（minCompileSdk 35） |
| room | 2.8.5 | 可 |
| datastore | 1.3.0 | 可 |
| okhttp | 5.4.0 | 5.5.x 要 37 |
| coil | 3.5.0 | 3.6.x 要 37 |
| hilt-navigation-compose | 1.3.0 | 1.4.0 会拉 lifecycle 2.11，要 37 |

> 注意：这几个库的版本互相牵一发动全身，例如单独把 `hilt-navigation-compose` 升到 1.4.0 就会通过传递依赖把 lifecycle 顶到 2.11。

---

## 4. `kotlin-stdlib` 被传递升到 2.4.x（Kotlin 元数据不兼容）

现象：编译报 `Incompatible classes were found in dependencies`、`Module was compiled with an incompatible version of Kotlin. The binary version of its metadata is 2.4.0, expected version is 2.2.0`。

根因：AGP 9.0.1 内置 Kotlin 固件版本是 **2.2.10**，而多个 AndroidX / Coil / 序列化库会传递引入 `kotlin-stdlib 2.3/2.4`。

已在 [app/build.gradle.kts](app/build.gradle.kts) 末尾强制统一：

```kotlin
configurations.configureEach {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-stdlib:${libs.versions.kotlin.get()}")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk7:${libs.versions.kotlin.get()}")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:${libs.versions.kotlin.get()}")
    }
}
```

`kotlinx-serialization-json` 同步降到 **1.9.0**（1.13.0 会要求更高 Kotlin）。升级 Kotlin 时需同步检查这个 force 块。

---

## 5. 版本目录（TOML）注意事项

- 手改 `libs.versions.toml` 时注意：`okhttp` 等库的别名不能和 `[versions]` 里的键冲突；不要把 `xxx = { group = ... }` 误替换成 `xxx = "1.0"`。
- `[libraries]` 中别名重复（本次出现过 `hilt-android` 定义两次）会导致 TOML 解析失败，报 `previously defined at line`。

---

## 6. 代码层面的经验

- **`hiltViewModel()` 的包已迁移**：用 `androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel`，旧的 `androidx.hilt.navigation.compose.hiltViewModel` 已 deprecated。
- **Flow 里的局部函数不能直接 `emit`**：`flow { ... }` 的 `FlowCollector` 只在内联 lambda 内可见，局部 `suspend fun` 无法调用 `emit`。改写为返回值的局部函数，或者把 emit 放在主循环里（参考 [SseParser.kt](app/src/main/java/com/aichat/app/data/remote/SseParser.kt) 的 `pending()` 写法）。
- `data class` 默认参数不能引用前面声明的属性，需写成独立表达式（本次 `ProviderEditUiState.baseUrl` 少写了 `=` 导致编译报错）。
- `material-icons-core` 只有少量图标，`ChatBubble` / `Contacts` 等在 `material-icons-extended`，已加依赖。
- 测试里如果要从 `flow` 收集到 `List`，用 `kotlinx.coroutines.flow.toList()`；`MockWebServer` 可用于模拟 SSE 响应（见 [OpenAiCompatClientTest.kt](app/src/test/java/com/aichat/app/data/remote/OpenAiCompatClientTest.kt)）。

---

## 7. 环境与路径相关

- 本机默认 `java` 是 JDK 8，直接跑 Gradle 会失败；务必先设置 `JAVA_HOME` 到 JDK 17。
- 没有 Android 设备/模拟器时只能做 `assembleDebug` 和单元测试，界面行为（导航、滚动、输入）没有实机验证。
- 首次构建需要下载大量依赖，会耗时 2–4 分钟；后续增量构建约 1 分钟。

---

## 8. 3D 角色的纯逻辑测试

`app/src/main/assets/role/gesture.js`、`wardrobe.js` 与 `cloth.js` 不依赖 DOM、three 或 Android，可用 Node 直接验证手势阈值、轻点判定、抚摸强度、双指缩放范围、单品穿搭键（`wardrobe.test.mjs` 还会核对 JS 与 `RoleOutfit.kt` 的单品 ID 是否一致）以及袖口拉伸上限、弹簧回弹与破口椭圆判定：

```powershell
node --test app/src/test/js/gesture.test.mjs
node --test app/src/test/js/wardrobe.test.mjs
node --test app/src/test/js/cloth.test.mjs
```

新增 `app/src/main/assets/role/` 下的脚本时，必须同时登记到 [RoleStage.kt](app/src/main/java/com/aichat/app/ui/chat/RoleStage.kt) 的 `assets` 白名单，否则 WebView 会收到 404。检查脚本语法可把文件复制为 `.mjs` 后执行 `node --check`；WebView 侧仍需真机确认 WebGL 2、指针事件和手势阈值。
