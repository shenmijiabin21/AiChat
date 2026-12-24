package com.aichat.app.data.remote

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import okhttp3.Response

/**
 * 把 SSE 响应体解析成 `event:` 与 `data:` 行。兼容 `\n`、`\r\n` 和跨 chunk 的事件。
 * 以空行分隔事件；注释行（以 `:` 开头）忽略。
 */
object SseParser {
    data class Event(val event: String?, val data: String)

    fun parse(body: String): List<Event> =
        parseLines(body.lineSequence())

    fun parseLines(lines: Sequence<String>): List<Event> {
        val events = mutableListOf<Event>()
        var eventName: String? = null
        val dataLines = StringBuilder()
        var hasData = false

        fun flush() {
            if (hasData) {
                events += Event(eventName, dataLines.toString())
            }
            eventName = null
            dataLines.clear()
            hasData = false
        }

        for (raw in lines) {
            val line = raw.trimEnd('\r')
            when {
                line.isEmpty() -> flush()
                line.startsWith(":") -> Unit
                line.startsWith("event:") -> eventName = line.removePrefix("event:").trim()
                line.startsWith("data:") -> {
                    if (hasData) dataLines.append('\n')
                    dataLines.append(line.removePrefix("data:").trimStart())
                    hasData = true
                }
                else -> Unit
            }
        }
        flush()
        return events
    }

    /** 流式读取 Response 的 source，逐事件发射。调用方负责关闭 source。 */
    fun stream(response: Response): Flow<Event> = flow {
        val source = response.body.source()
        var eventName: String? = null
        val dataLines = StringBuilder()
        var hasData = false

        fun pending(): Event? {
            val event = if (hasData) Event(eventName, dataLines.toString()) else null
            eventName = null
            dataLines.clear()
            hasData = false
            return event
        }

        while (true) {
            val line = source.readUtf8Line()
            if (line == null) {
                pending()?.let { emit(it) }
                break
            }
            val trimmed = line.trimEnd('\r')
            when {
                trimmed.isEmpty() -> pending()?.let { emit(it) }
                trimmed.startsWith(":") -> Unit
                trimmed.startsWith("event:") -> eventName = trimmed.removePrefix("event:").trim()
                trimmed.startsWith("data:") -> {
                    if (hasData) dataLines.append('\n')
                    dataLines.append(trimmed.removePrefix("data:").trimStart())
                    hasData = true
                }
                else -> Unit
            }
        }
    }
}
