package com.aichat.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aichat.app.domain.markdown.MarkdownBlock
import com.aichat.app.domain.markdown.MarkdownParser

/**
 * 渲染消息正文：代码块带语言标签与复制按钮，其余块级元素按轻量样式排版。
 * [isStreaming] 为 true 时按纯文本渲染，避免流式阶段每 50ms 重解析整段 Markdown；
 * 生成结束后再切回 Markdown 解析。
 */
@Composable
fun MarkdownMessage(
    content: String,
    textColor: Color,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false,
) {
    if (isStreaming) {
        SelectionContainer(modifier = modifier) {
            Text(
                text = content,
                color = textColor,
                fontSize = 16.sp,
                lineHeight = 22.sp,
            )
        }
        return
    }
    val blocks = remember(content) { MarkdownParser.parse(content) }
    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            blocks.forEachIndexed { index, block ->
                key(index, block) {
                    when (block) {
                        is MarkdownBlock.Paragraph -> InlineText(block.text, textColor)
                        is MarkdownBlock.Heading -> InlineText(
                            text = block.text,
                            textColor = textColor,
                            bold = true,
                            fontSize = when (block.level) {
                                1 -> 19.sp
                                2 -> 17.sp
                                else -> 16.sp
                            },
                        )
                        is MarkdownBlock.BulletItem -> Row {
                            Text("•", color = textColor, modifier = Modifier.padding(end = 6.dp))
                            InlineText(block.text, textColor, modifier = Modifier.weight(1f))
                        }
                        is MarkdownBlock.Quote -> Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = "▍",
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                modifier = Modifier.padding(end = 6.dp),
                            )
                            InlineText(block.text, textColor, modifier = Modifier.weight(1f))
                        }
                        is MarkdownBlock.CodeBlock -> CodeBlockView(block)
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun CodeBlockView(block: MarkdownBlock.CodeBlock) {
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = block.language ?: "code",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            IconButton(onClick = { clipboard.setText(AnnotatedString(block.code)) }) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = "复制代码",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(0.dp),
                )
            }
        }
        Text(
            text = block.code,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
        )
    }
}

/** 行内样式：`code`、**粗体**、[链接](url) 按纯文本简化处理（保留原文但弱化标记）。 */
@Composable
private fun InlineText(
    text: String,
    textColor: Color,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    fontSize: androidx.compose.ui.unit.TextUnit = 16.sp,
) {
    val cleaned = remember(text) { stripInlineMarkup(text) }
    Text(
        text = cleaned,
        color = textColor,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontSize = fontSize,
        lineHeight = 22.sp,
        modifier = modifier,
    )
}

/** Markdown 行内标记只做弱化：去掉 **、__ 和反引号，[文本](url) 保留文本。 */
internal fun stripInlineMarkup(text: String): String {
    var s = text
    s = s.replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1")
    s = s.replace("**", "").replace("__", "")
    s = s.replace("`", "")
    return s
}
