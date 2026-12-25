package com.aichat.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.aichat.app.ui.AiChatApp
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // 系统 SplashScreen（Android 12+ 与兼容旧版本），随后由应用内玻璃启动动画接管。
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // 透明系统栏：玻璃背景延伸到状态栏下方，图标颜色跟随明暗主题自动切换。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        // 旋转或恢复 Activity 时直接回到原页面，即使上次旋转发生在入场动画途中。
        val animateLaunch = savedInstanceState == null
        setContent { AiChatApp(animateLaunch = animateLaunch) }
    }
}
