package com.xieqinglin.fitness.backup

import com.xieqinglin.fitness.domain.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.OffsetDateTime

val fitnessJson = Json { encodeDefaults = true; prettyPrint = false; isLenient = false }

@Serializable data class RecordCounts(val weights: Int, val plans: Int, val executions: Int, val templates: Int,
    val definitions: Int = 0, val sessions: Int = 0, val sources: Int = 0)
@Serializable data class Backup(
    val schemaVersion: Int,
    val exportedAt: String,
    val counts: RecordCounts,
    val data: FitnessData,
)

object BackupCodec {
    const val MAX_BYTES = 32 * 1024 * 1024
    fun counts(data: FitnessData) = RecordCounts(data.weights.size, data.plans.size, data.executions.size, data.templates.size,
        data.settings.library.size, data.settings.sessions.size, data.settings.sources.size)
    fun encode(data: FitnessData): String = fitnessJson.encodeToString(Backup(5, now(), counts(data), data))

    fun decode(text: String, today: LocalDate = LocalDate.now(), allowFutureHistory: Boolean = false): Backup {
        require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "备份文件不能超过 32 MB" }
        var root = fitnessJson.parseToJsonElement(text).jsonObject
        val version = root["schemaVersion"]?.jsonPrimitive?.intOrNull
        require(version in 1..5) { "备份版本不兼容，支持 schemaVersion 1 至 5" }
        if (version == 1) {
            val data = requireNotNull(root["data"]).jsonObject
            val settings = requireNotNull(data["settings"]).jsonObject
            require("loadUnit" !in settings) { "v1 备份包含不支持的字段" }
            root = JsonObject(root + ("data" to JsonObject(data + ("settings" to JsonObject(settings +
                ("loadUnit" to requireNotNull(settings["unit"]) { "备份缺少单位" }))))))
        }
        if (version in 1..2) {
            val data = requireNotNull(root["data"]).jsonObject
            val executions = requireNotNull(data["executions"]) as JsonArray
            val migrated = executions.map { element ->
                val record = element.jsonObject
                require("completedSets" !in record) { "旧版备份包含不支持的训练组字段" }
                val complete = record["kindSnapshot"]?.jsonPrimitive?.content == "STRENGTH" && record["status"]?.jsonPrimitive?.content == "DONE"
                val sets = record["actual"]?.jsonObject?.get("sets") as? JsonArray
                val indices = if (complete) requireNotNull(sets).indices.map { JsonPrimitive(it) } else emptyList()
                JsonObject(record + ("completedSets" to JsonArray(indices)))
            }
            root = JsonObject(root + ("data" to JsonObject(data + ("executions" to JsonArray(migrated)))))
        }
        val backup = fitnessJson.decodeFromJsonElement(Backup.serializer(), root)
        val normalized = fitnessJson.parseToJsonElement(fitnessJson.encodeToString(backup))
        val shape = if (version!! < 5) beforeV5(normalized) else normalized
        checkTypes(root, if (version < 4) legacyShape(shape) else shape)
        OffsetDateTime.parse(backup.exportedAt)
        Rules.validate(backup.data, today, allowFutureHistory)
        require(backup.counts == counts(backup.data)) { "备份记录数量校验失败" }
        return backup
    }

    private fun beforeV5(element: JsonElement): JsonElement = when (element) {
        is JsonArray -> JsonArray(element.map(::beforeV5))
        is JsonObject -> {
            val removed = when {
                "reps" in element -> setOf("rightReps", "loadMode")
                "sets" in element -> setOf("repetitionMode")
                "actual" in element -> setOf("leftCompletedSetIds", "rightCompletedSetIds")
                else -> emptySet()
            }
            JsonObject(element.filterKeys { it !in removed }.mapValues { beforeV5(it.value) })
        }
        else -> element
    }

    // Only fields introduced in v4 may be defaulted for older files. All original keys remain mandatory.
    private fun legacyShape(element: JsonElement): JsonElement = when (element) {
        is JsonArray -> JsonArray(element.map(::legacyShape))
        is JsonObject -> {
            val removed = when {
                "reps" in element && "loadGrams" in element -> setOf("id")
                "target" in element && "temporary" in element -> setOf("definitionId")
                "actual" in element -> setOf("completedSetIds", "note")
                "unit" in element && "loadUnit" in element -> setOf("library", "sessions", "sources")
                "weights" in element && "executions" in element && element["weights"] is JsonPrimitive -> setOf("definitions", "sessions", "sources")
                else -> emptySet()
            }
            JsonObject(element.filterKeys { it !in removed }.mapValues { legacyShape(it.value) })
        }
        else -> element
    }

    private fun checkTypes(input: JsonElement, normalized: JsonElement) {
        when {
            input is JsonObject && normalized is JsonObject -> {
                require(input.keys == normalized.keys) { "备份缺少字段，请使用完整的导出文件" }
                input.forEach { (key, value) -> checkTypes(value, requireNotNull(normalized[key])) }
            }
            input is JsonArray && normalized is JsonArray -> input.zip(normalized).forEach { (a, b) -> checkTypes(a, b) }
            input is JsonPrimitive && normalized is JsonPrimitive -> require(input.isString == normalized.isString) { "备份字段类型错误：数字、布尔值与字符串不能混用" }
            else -> error("备份字段结构错误")
        }
    }
}
