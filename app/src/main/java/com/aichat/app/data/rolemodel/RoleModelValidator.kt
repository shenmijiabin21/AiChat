package com.aichat.app.data.rolemodel

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** 导入前对单个 VRM/GLB 文件的结构校验结果（纯逻辑，便于单元测试）。 */
sealed interface RoleModelCheck {
    data object Valid : RoleModelCheck
    data class Invalid(val reason: String) : RoleModelCheck
}

/**
 * 与渲染页 scene.js 的 checkModel 对应：只解析数据，不执行任何内容，
 * 拒绝外链资源、散装 glTF 与缺少 VRM 扩展的文件。
 */
object RoleModelValidator {
    const val MAX_BYTES = 32 * 1024 * 1024
    private const val GLB_MAGIC = 0x46546C67
    private const val CHUNK_JSON = 0x4E4F534A
    private const val HEADER_BYTES = 20

    fun validate(data: ByteArray): RoleModelCheck {
        if (data.isEmpty()) return RoleModelCheck.Invalid("模型文件为空")
        if (data.size > MAX_BYTES) return RoleModelCheck.Invalid("模型文件不能超过 32 MiB")
        if (data.size < HEADER_BYTES) return RoleModelCheck.Invalid("不是有效的 VRM 文件（GLB 2）")
        fun word(offset: Int): Int =
            (data[offset].toInt() and 0xFF) or
                ((data[offset + 1].toInt() and 0xFF) shl 8) or
                ((data[offset + 2].toInt() and 0xFF) shl 16) or
                ((data[offset + 3].toInt() and 0xFF) shl 24)

        if (word(0) != GLB_MAGIC || word(4) != 2 || word(8) != data.size) {
            return RoleModelCheck.Invalid("不是有效的 VRM 文件（GLB 2）")
        }
        val jsonLength = word(12)
        if (word(16) != CHUNK_JSON || jsonLength <= 0 || jsonLength > data.size - HEADER_BYTES) {
            return RoleModelCheck.Invalid("不是有效的 VRM 文件（GLB 2）")
        }
        val json = runCatching {
            Json.parseToJsonElement(String(data, HEADER_BYTES, jsonLength, Charsets.UTF_8)) as? JsonObject
        }.getOrNull() ?: return RoleModelCheck.Invalid("模型描述无法解析")

        val extensions = json["extensions"] as? JsonObject
        if (extensions?.get("VRMC_vrm") == null && extensions?.get("VRM") == null) {
            return RoleModelCheck.Invalid("不是 VRM 角色模型（缺少 VRM 扩展）")
        }

        val buffers = json["buffers"] as? JsonArray
        val buffer = buffers?.singleOrNull() as? JsonObject
            ?: return RoleModelCheck.Invalid("仅支持单文件内嵌数据的 VRM")
        if (buffer["uri"] != null) return RoleModelCheck.Invalid("仅支持单文件内嵌数据的 VRM")
        val bufferLength = (buffer["byteLength"] as? JsonPrimitive)?.intOrNull
            ?: return RoleModelCheck.Invalid("模型数据不完整")
        if (bufferLength <= 0 || bufferLength > data.size) {
            return RoleModelCheck.Invalid("模型数据不完整")
        }

        val accessors = json["accessors"] as? JsonArray
        if (accessors != null) {
            for (item in accessors) {
                val count = ((item as? JsonObject)?.get("count") as? JsonPrimitive)?.intOrNull
                if (count == null || count < 0 || count > data.size) {
                    return RoleModelCheck.Invalid("模型数据不完整")
                }
            }
        }

        val bufferViews = json["bufferViews"] as? JsonArray
        val images = json["images"] as? JsonArray
        if (images != null) {
            for (item in images) {
                val image = item as? JsonObject ?: return RoleModelCheck.Invalid("仅支持内嵌贴图的 VRM")
                if (image["uri"] != null) return RoleModelCheck.Invalid("仅支持内嵌贴图的 VRM")
                val viewIndex = (image["bufferView"] as? JsonPrimitive)?.intOrNull
                if (viewIndex == null || viewIndex < 0) return RoleModelCheck.Invalid("仅支持内嵌贴图的 VRM")
                val view = bufferViews?.getOrNull(viewIndex) as? JsonObject
                    ?: return RoleModelCheck.Invalid("模型贴图数据不完整")
                if (view["uri"] != null) return RoleModelCheck.Invalid("仅支持内嵌贴图的 VRM")
                val viewLength = (view["byteLength"] as? JsonPrimitive)?.intOrNull
                if (viewLength == null || viewLength <= 0 || viewLength > bufferLength) {
                    return RoleModelCheck.Invalid("模型贴图数据不完整")
                }
            }
        }
        return RoleModelCheck.Valid
    }
}
