package com.aichat.app.ui.me

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aichat.app.BuildConfig
import com.aichat.app.ui.components.GlassNavBar
import com.aichat.app.ui.splash.GlassLogoBadge
import com.aichat.app.ui.theme.LocalGlassStyle
import com.aichat.app.ui.theme.glass

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val style = LocalGlassStyle.current
    Column(Modifier.fillMaxSize()) {
        GlassNavBar(title = "关于应用", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GlassLogoBadge(Modifier.size(84.dp))
                Text(
                    text = "AI 好友",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = style.textPrimary,
                    modifier = Modifier.padding(top = 14.dp),
                )
                Text(
                    text = "版本 ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.labelMedium,
                    color = style.textSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(
                    text = "和你的 AI 伙伴聊聊天",
                    style = MaterialTheme.typography.bodyMedium,
                    color = style.textSecondary,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp), elevation = 8.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("产品说明", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                Text(
                    "一款本地优先的 AI 角色聊天应用：配置自己的模型渠道，创建或挑选 AI 好友，与拥有独立人格的伙伴私聊或群聊。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = style.textSecondary,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp), elevation = 8.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("隐私与数据", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                listOf(
                    "无需账号登录，不接入云同步",
                    "聊天记录、好友与设置只保存在本机",
                    "模型 API Key 使用系统 Keystore 加密存储",
                    "导出备份默认不包含 API Key",
                ).forEach { line ->
                    Text("· $line", style = MaterialTheme.typography.bodyMedium, color = style.textSecondary)
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp), elevation = 8.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("使用帮助", style = MaterialTheme.typography.titleMedium, color = style.textPrimary)
                Text(
                    "1. 在「我的 → 模型设置」添加模型渠道并填写 API Key。\n" +
                        "2. 在「AI 伙伴」选择或创建好友，绑定渠道与模型。\n" +
                        "3. 回到「消息」点击好友开始聊天；在聊天页右上角可更换背景与外观。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = style.textSecondary,
                )
            }

            Text(
                text = "本地优先 · 数据只保存在本机",
                style = MaterialTheme.typography.labelSmall,
                color = style.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }
    }
}
