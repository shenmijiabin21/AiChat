package com.aichat.app.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.aichat.app.R
import com.aichat.app.data.background.BackgroundRefs
import com.aichat.app.data.datastore.ThemeMode
import com.aichat.app.ui.contacts.ContactsScreen
import com.aichat.app.ui.me.AboutScreen
import com.aichat.app.ui.me.AppearanceScreen
import com.aichat.app.ui.me.MeScreen
import com.aichat.app.ui.me.SettingsViewModel
import com.aichat.app.ui.messages.HistoryScreen
import com.aichat.app.ui.messages.MessagesScreen
import com.aichat.app.ui.providers.ProviderEditScreen
import com.aichat.app.ui.providers.ProvidersScreen
import com.aichat.app.ui.providers.ProvidersViewModel
import com.aichat.app.ui.theme.AiChatTheme
import com.aichat.app.ui.theme.GlassBackground
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Tab(val route: String, val labelRes: Int, val icon: ImageVector)

private val Tabs = listOf(
    Tab("messages", R.string.tab_messages, Icons.Outlined.ChatBubbleOutline),
    Tab("contacts", R.string.tab_partners, Icons.Outlined.Group),
    Tab("me", R.string.tab_me, Icons.Outlined.Person),
)

@Composable
fun AiChatApp(animateLaunch: Boolean = true) {
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val settings by settingsViewModel.settings.collectAsState()
    val badgesViewModel: AppBadgesViewModel = hiltViewModel()
    val unreadConversations by badgesViewModel.unreadConversations.collectAsState()
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val backdropImage = remember(settings.chatBackground) {
        BackgroundRefs.resolve(context, settings.chatBackground)
    }
    AiChatTheme(
        darkTheme = dark,
        fontScale = settings.fontSizeScale,
        glassOpacity = settings.glassOpacity,
        // 低性能模式：关闭实时背景模糊，优先清晰流畅与省电。
        glassBlur = if (settings.lowPerformanceMode) 0f else settings.glassBlur,
        backdropImage = backdropImage,
        lowPower = settings.lowPerformanceMode,
    ) {
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            // 系统栏图标颜色跟随应用内主题（而不是系统主题），玻璃背景在深色下也能看清状态栏图标。
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route
        val isTab = Tabs.any { it.route == currentRoute }

        // 应用内玻璃启动动画：仅在首次进入时播放，之后转屏/返回不再出现。
        var splashPlayed by remember { mutableStateOf(!animateLaunch) }

        GlassBackground {
            Box(Modifier.fillMaxSize()) {
                val tabRoutes = Tabs.map { it.route }
                // Tab 间左右切换：按 Tab 顺序判断方向；其它跳转（进入详情）统一从右滑入、返回反向。
                fun AnimatedContentTransitionScope<androidx.navigation.NavBackStackEntry>.tabDelta(): Int {
                    val from = tabRoutes.indexOf(initialState.destination.route)
                    val to = tabRoutes.indexOf(targetState.destination.route)
                    return if (from >= 0 && to >= 0) to - from else 0
                }
                NavHost(
                    navController = navController,
                    startDestination = "messages",
                    modifier = Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
                    enterTransition = {
                        val delta = tabDelta()
                        if (delta != 0) {
                            val dir = if (delta > 0) 1 else -1
                            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)) +
                                androidx.compose.animation.slideInHorizontally(
                                    animationSpec = androidx.compose.animation.core.tween(320),
                                    initialOffsetX = { dir * it / 4 },
                                )
                        } else {
                            androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260)) +
                                androidx.compose.animation.slideInHorizontally(
                                    animationSpec = androidx.compose.animation.core.tween(300),
                                    initialOffsetX = { it / 5 },
                                )
                        }
                    },
                    exitTransition = {
                        val delta = tabDelta()
                        if (delta != 0) {
                            val dir = if (delta > 0) -1 else 1
                            androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) +
                                androidx.compose.animation.slideOutHorizontally(
                                    animationSpec = androidx.compose.animation.core.tween(320),
                                    targetOffsetX = { dir * it / 6 },
                                )
                        } else {
                            androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220)) +
                                androidx.compose.animation.slideOutHorizontally(
                                    animationSpec = androidx.compose.animation.core.tween(280),
                                    targetOffsetX = { -it / 8 },
                                )
                        }
                    },
                    popEnterTransition = {
                        androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(240)) +
                            androidx.compose.animation.slideInHorizontally(
                                animationSpec = androidx.compose.animation.core.tween(300),
                                initialOffsetX = { -it / 5 },
                            )
                    },
                    popExitTransition = {
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(220)) +
                            androidx.compose.animation.slideOutHorizontally(
                                animationSpec = androidx.compose.animation.core.tween(280),
                                targetOffsetX = { it / 8 },
                            )
                    },
                ) {
                composable("messages") {
                    MessagesScreen(
                        onThreadClick = { threadId -> navController.navigate("chat/$threadId") },
                        onOpenGroupEdit = { threadId -> navController.navigate("group_edit?threadId=$threadId") },
                        onFriendClick = { friendId -> navController.navigate("chat/$friendId") },
                        onSeeAllPartners = {
                            navController.navigate("contacts") {
                                popUpTo("messages") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onAddFriend = { navController.navigate("friend_edit") },
                    )
                }
                composable("contacts") {
                    ContactsScreen(
                        onFriendClick = { friendId -> navController.navigate("chat/$friendId") },
                        onAddFriend = { navController.navigate("friend_edit") },
                        onOpenMemories = { friendId -> navController.navigate("memories/$friendId") },
                        onCreateGroup = { navController.navigate("group_edit") },
                        onOpenFriendEdit = { friendId -> navController.navigate("friend_edit?id=$friendId") },
                    )
                }
                composable("group_edit?threadId={threadId}") {
                    com.aichat.app.ui.group.GroupEditScreen(
                        onBack = { navController.popBackStack() },
                        onCreated = { newThreadId ->
                            navController.navigate("chat/$newThreadId") {
                                popUpTo("group_edit?threadId={threadId}") { inclusive = true }
                            }
                        },
                    )
                }
                composable("memories/{friendId}") {
                    com.aichat.app.ui.memories.MemoriesScreen(onBack = { navController.popBackStack() })
                }
                composable("panel/{panel}/{friendId}") { entry ->
                    val panel = entry.arguments?.getString("panel").orEmpty()
                    val friendId = entry.arguments?.getString("friendId").orEmpty()
                    when (panel) {
                        "companion" -> com.aichat.app.ui.companion.CompanionPanelScreen(onBack = { navController.popBackStack() })
                        "study" -> com.aichat.app.ui.study.StudyPanelScreen(
                            onBack = { navController.popBackStack() },
                            onContinuePractice = { topic ->
                                // 继续练习：返回该好友私聊并填入针对性提示，由用户确认后发送（P6-05）。
                                val prompt = "继续复习「$topic」：先回顾我上次做错的题，再讲一遍要点并给出一道针对性练习。"
                                val focus = com.aichat.app.domain.role.RoleFocus(
                                    com.aichat.app.domain.role.FocusType.WEAK_STUDY, topic,
                                )
                                navController.navigate(
                                    "chat/$friendId?prompt=${android.net.Uri.encode(prompt)}&focus=${android.net.Uri.encode(com.aichat.app.domain.role.RoleFocus.encode(focus))}"
                                ) {
                                    popUpTo("panel/{panel}/{friendId}") { inclusive = true }
                                }
                            },
                        )
                        "life" -> com.aichat.app.ui.life.LifePanelScreen(onBack = { navController.popBackStack() })
                    }
                }
                composable(
                    route = "chat/{threadId}?messageId={messageId}&prompt={prompt}&focus={focus}",
                    arguments = listOf(
                        androidx.navigation.navArgument("messageId") { nullable = true; defaultValue = null },
                        androidx.navigation.navArgument("prompt") { nullable = true; defaultValue = null },
                        androidx.navigation.navArgument("focus") { nullable = true; defaultValue = null },
                    ),
                ) { entry ->
                    com.aichat.app.ui.chat.ChatScreen(
                        onBack = { navController.popBackStack() },
                        settings = settings,
                        onOpenAppearance = { navController.navigate("appearance") },
                        onOpenTopic = { threadId -> navController.navigate("chat/$threadId") },
                        onOpenFriendEdit = { friendId -> navController.navigate("friend_edit?id=$friendId") },
                        onOpenRolePanel = { panel, friendId ->
                            navController.navigate("panel/$panel/$friendId")
                        },
                    )
                }
                composable("appearance") {
                    AppearanceScreen(onBack = { navController.popBackStack() })
                }
                composable("history") {
                    HistoryScreen(
                        onBack = { navController.popBackStack() },
                        onThreadClick = { threadId -> navController.navigate("chat/$threadId") },
                        onMessageClick = { threadId, messageId ->
                            navController.navigate("chat/$threadId?messageId=$messageId")
                        },
                    )
                }
                composable("favorites") {
                    com.aichat.app.ui.messages.FavoritesScreen(onBack = { navController.popBackStack() })
                }
                composable("about") {
                    AboutScreen(onBack = { navController.popBackStack() })
                }
                composable("friend_edit?id={id}") {
                    com.aichat.app.ui.contacts.FriendEditScreen(
                        friendId = it.arguments?.getString("id")?.takeIf { id -> id.isNotBlank() && id != "null" },
                        onBack = { navController.popBackStack() },
                        onCloned = { newId -> navController.navigate("friend_edit?id=$newId") },
                    )
                }
                composable("me") {
                    val meViewModel: com.aichat.app.ui.me.MeViewModel = hiltViewModel()
                    val meMessage by meViewModel.message.collectAsState()
                    val meBusy by meViewModel.busy.collectAsState()
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    val createZipLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")
                    ) { uri ->
                        if (uri != null) {
                            scope.launch {
                                val bytes = meViewModel.exportZip()
                                if (bytes == null) {
                                    meViewModel.setMessage("导出失败：无法读取本地数据")
                                    return@launch
                                }
                                val ok = withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    runCatching {
                                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                                            ?: error("无法打开输出文件")
                                    }.isSuccess
                                }
                                meViewModel.setMessage(if (ok) "已导出完整备份（含头像与背景，不含 API Key）" else "导出失败：无法写入文件")
                            }
                        }
                    }
                    val createJsonLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
                    ) { uri ->
                        if (uri != null) {
                            scope.launch {
                                val json = meViewModel.exportJson()
                                if (json == null) {
                                    meViewModel.setMessage("导出失败：无法读取本地数据")
                                    return@launch
                                }
                                val ok = withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    runCatching {
                                        context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                                            ?: error("无法打开输出文件")
                                    }.isSuccess
                                }
                                meViewModel.setMessage(if (ok) "已导出 JSON 数据（不含 API Key 与图片）" else "导出失败：无法写入文件")
                            }
                        }
                    }
                    val openDocLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
                    ) { uri ->
                        if (uri != null) {
                            scope.launch {
                                val bytes = withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    runCatching {
                                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                    }.getOrNull()
                                }
                                if (bytes == null || bytes.isEmpty()) {
                                    meViewModel.setMessage("导入失败：无法读取文件")
                                } else {
                                    meViewModel.importBytes(bytes)
                                }
                            }
                        }
                    }
                    val showEncryptExportDialog = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    val encryptPassword = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
                    val pendingEncrypted by meViewModel.pendingEncrypted.collectAsState()
                    val decryptPassword = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
                    val createEncryptedLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")
                    ) { uri ->
                        if (uri != null) {
                            val pw = encryptPassword.value
                            encryptPassword.value = ""
                            scope.launch {
                                val text = meViewModel.exportEncryptedZip(pw)
                                if (text == null) {
                                    meViewModel.setMessage(meViewModel.message.value ?: "导出失败")
                                    return@launch
                                }
                                val ok = withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    runCatching {
                                        context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
                                            ?: error("无法打开输出文件")
                                    }.isSuccess
                                }
                                meViewModel.setMessage(if (ok) "已导出加密备份（请牢记密码）" else "导出失败：无法写入文件")
                            }
                        }
                    }
                    MeScreen(
                        settings = settings,
                        onProviderClick = { navController.navigate("providers") },
                        onExport = { createZipLauncher.launch("aichat-backup.zip") },
                        onExportJson = { createJsonLauncher.launch("aichat-backup.json") },
                        onExportEncrypted = { showEncryptExportDialog.value = true },
                        onImport = { openDocLauncher.launch(arrayOf("application/zip", "application/json", "application/octet-stream", "text/*", "*/*")) },
                        importBusy = meBusy,
                        importMessage = meMessage,
                        onOpenAppearance = { navController.navigate("appearance") },
                        onOpenAi = {
                            navController.navigate("contacts") {
                                popUpTo("messages") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenHistory = { navController.navigate("history") },
                        onOpenFavorites = { navController.navigate("favorites") },
                        onOpenGlobalMemories = { navController.navigate("memories/global") },
                        onOpenAbout = { navController.navigate("about") },
                    )
                    if (showEncryptExportDialog.value) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = { showEncryptExportDialog.value = false },
                            title = { Text("设置备份密码") },
                            text = {
                                androidx.compose.material3.OutlinedTextField(
                                    value = encryptPassword.value,
                                    onValueChange = { encryptPassword.value = it },
                                    label = { Text("密码（至少 6 位，不会保存）") },
                                    singleLine = true,
                                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                )
                            },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = {
                                    if (encryptPassword.value.length < 6) {
                                        meViewModel.setMessage("密码至少 6 位")
                                    } else {
                                        showEncryptExportDialog.value = false
                                        createEncryptedLauncher.launch("aichat-backup-encrypted.txt")
                                    }
                                }) { Text("导出") }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = { showEncryptExportDialog.value = false }) { Text("取消") }
                            },
                        )
                    }
                    if (pendingEncrypted != null) {
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = {
                                decryptPassword.value = ""
                                meViewModel.cancelDecrypt()
                            },
                            title = { Text("输入备份密码") },
                            text = {
                                androidx.compose.material3.OutlinedTextField(
                                    value = decryptPassword.value,
                                    onValueChange = { decryptPassword.value = it },
                                    label = { Text("密码") },
                                    singleLine = true,
                                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                )
                            },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = {
                                    val pw = decryptPassword.value
                                    decryptPassword.value = ""
                                    meViewModel.decryptAndImport(pw)
                                }, enabled = decryptPassword.value.isNotEmpty()) { Text("解密并导入") }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = {
                                    decryptPassword.value = ""
                                    meViewModel.cancelDecrypt()
                                }) { Text("取消") }
                            },
                        )
                    }
                }
                composable("providers") {
                    val vm: ProvidersViewModel = hiltViewModel()
                    ProvidersScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onAdd = { navController.navigate("provider_edit") },
                        onEdit = { id -> navController.navigate("provider_edit?id=$id") },
                    )
                }
                composable("provider_edit?id={id}") { entry ->
                    val id = entry.arguments?.getString("id")?.takeIf { it.isNotBlank() && it != "null" }
                    ProviderEditScreen(
                        providerId = id,
                        onBack = { navController.popBackStack() },
                    )
                }
                }
                // 悬浮胶囊底部导航：覆盖在内容之上，页面内容通过 bottom padding 让出空间。
                if (isTab) {
                    GlassTabBar(
                        tabs = Tabs.map { tab ->
                            GlassTab(
                                route = tab.route,
                                label = stringResource(tab.labelRes),
                                icon = tab.icon,
                                badgeCount = if (tab.route == "messages") unreadConversations else 0,
                            )
                        },
                        currentRoute = currentRoute,
                        onSelect = { tab ->
                            navController.navigate(tab.route) {
                                popUpTo("messages") { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
                // 最后绘制启动层，避免页面的不透明背景遮住动画。
                if (!splashPlayed) {
                    com.aichat.app.ui.splash.GlassSplashOverlay { splashPlayed = true }
                }
            }
        }
    }
}

/** 供各 Tab 页内容底部留白，避免被悬浮胶囊底栏遮挡。 */
val GlassTabBarSpace = 96.dp
