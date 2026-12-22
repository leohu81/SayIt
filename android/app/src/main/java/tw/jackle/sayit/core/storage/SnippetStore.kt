package tw.jackle.sayit.core.storage

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.time.Instant
import java.util.UUID

data class SnippetEntry(
    val id: String = UUID.randomUUID().toString(),
    val trigger: String,
    val aliases: List<String> = emptyList(),
    val content: String,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
)

data class SnippetImportResult(
    val added: Int,
    val updated: Int,
    val skipped: Int,
)

/**
 * 語音短語存放區：說出觸發詞（或別名）就插入預填內容。
 * 與詞庫分開存放，不進桌面同步、也不污染 Whisper 詞庫提示。
 * 內容可能含地址等敏感資料，只存在本機（App 已全域排除雲端備份）。
 */
class SnippetStore(
    private val file: File,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    fun list(): List<SnippetEntry> {
        if (!file.exists()) return emptyList()
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val arr = root.optJSONArray("snippets") ?: return emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    parseEntry(obj)?.let { add(it) }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun add(trigger: String, aliases: List<String>, content: String): Boolean {
        val entry = cleaned(
            SnippetEntry(trigger = trigger, aliases = aliases, content = content, updatedAtEpochMs = nowMs())
        ) ?: return false
        val current = list()
        if (hasDuplicateKey(entry, current)) return false
        save(listOf(entry) + current)
        return true
    }

    fun update(id: String, trigger: String, aliases: List<String>, content: String): Boolean {
        val current = list()
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return false
        val entry = cleaned(
            current[index].copy(
                trigger = trigger,
                aliases = aliases,
                content = content,
                updatedAtEpochMs = nowMs(),
            )
        ) ?: return false
        if (hasDuplicateKey(entry, current.filterNot { it.id == id })) return false
        save(current.toMutableList().apply { set(index, entry) })
        return true
    }

    fun remove(id: String) {
        save(list().filterNot { it.id == id })
    }

    /**
     * 匯出目前清單為簡單、可直接手改的 JSON 陣列：
     * `[{"trigger":"我的地址","aliases":[],"content":"..."}]`
     * 改完再匯入即可更新（以觸發詞對應）。
     */
    fun exportJson(): String {
        return JSONArray().apply {
            list().forEach { entry ->
                put(
                    JSONObject()
                        .put("trigger", entry.trigger)
                        .put("aliases", JSONArray(entry.aliases))
                        .put("content", entry.content)
                )
            }
        }.toString(2)
    }

    /** 完整備份格式（含 id 與更新時間），供還原／搬移；不適合手改。匯入同樣接受。 */
    fun exportBackupJson(exportedAt: Instant = Instant.now()): String {
        return JSONObject()
            .put("format", EXPORT_FORMAT)
            .put("version", EXPORT_VERSION)
            .put("exportedAt", exportedAt.toString())
            .put("snippets", JSONArray().apply { list().forEach { put(it.toJson()) } })
            .toString(2)
    }

    /**
     * 匯入短語。接受三種形狀：
     * 1. 簡單格式陣列 `[{"trigger":...,"aliases":[...],"content":...}]`（匯出的格式）
     * 2. 簡單格式單筆 `{"trigger":...,"content":...}`（aliases 可省略）
     * 3. 舊版備份格式 `{"format":"sayit-snippets","version":1,"snippets":[...]}`
     *
     * 以觸發詞對應：已存在的觸發詞更新別名與內容，新觸發詞新增；
     * 別名撞到其他筆、或欄位不完整者略過。
     */
    fun importJson(jsonText: String): SnippetImportResult {
        require(jsonText.toByteArray(Charsets.UTF_8).size <= MAX_IMPORT_BYTES) {
            "檔案超過 2 MB 上限"
        }
        val arr = parseImportArray(jsonText)
        require(arr.length() <= MAX_IMPORT_ENTRIES) { "單次匯入不可超過 $MAX_IMPORT_ENTRIES 筆" }

        val current = list().toMutableList()
        var added = 0
        var updated = 0
        var skipped = 0
        for (i in 0 until arr.length()) {
            val parsed = arr.optJSONObject(i)?.let { parseEntry(it) }
            if (parsed == null) {
                skipped++
                continue
            }
            val existingIndex = current.indexOfFirst {
                normalizeKey(it.trigger) == normalizeKey(parsed.trigger)
            }
            if (existingIndex >= 0) {
                val merged = parsed.copy(
                    id = current[existingIndex].id,
                    updatedAtEpochMs = nowMs(),
                )
                if (hasDuplicateKey(merged, current.filterIndexed { index, _ -> index != existingIndex })) {
                    skipped++
                    continue
                }
                current[existingIndex] = merged
                updated++
            } else if (hasDuplicateKey(parsed, current)) {
                skipped++
            } else {
                current.add(parsed.copy(id = UUID.randomUUID().toString(), updatedAtEpochMs = nowMs()))
                added++
            }
        }
        save(current)
        return SnippetImportResult(added = added, updated = updated, skipped = skipped)
    }

    private fun parseImportArray(jsonText: String): JSONArray {
        val root = try {
            JSONTokener(jsonText).nextValue()
        } catch (e: Exception) {
            throw IllegalArgumentException("JSON 格式錯誤：${e.message}")
        }
        return when (root) {
            is JSONArray -> root
            is JSONObject -> {
                val format = root.optString("format", "")
                when {
                    format == EXPORT_FORMAT -> {
                        val version = root.optInt("version", 0)
                        require(version == EXPORT_VERSION) { "不支援的短語版本（v$version）" }
                        root.optJSONArray("snippets")
                            ?: throw IllegalArgumentException("短語檔缺少 snippets")
                    }
                    format.isNotEmpty() ->
                        throw IllegalArgumentException("這不是 SayIt 短語檔（format 不符）")
                    root.has("trigger") -> JSONArray().put(root)
                    else -> throw IllegalArgumentException(
                        "格式不符：請用 [{\"trigger\":\"我的地址\",\"aliases\":[],\"content\":\"...\"}]"
                    )
                }
            }
            else -> throw IllegalArgumentException(
                "格式不符：請用 [{\"trigger\":\"我的地址\",\"aliases\":[],\"content\":\"...\"}]"
            )
        }
    }

    private fun parseEntry(obj: JSONObject): SnippetEntry? {
        val aliasArr = obj.optJSONArray("aliases")
        val aliases = buildList {
            if (aliasArr != null) {
                for (i in 0 until aliasArr.length()) add(aliasArr.optString(i, ""))
            } else {
                // 手改時也接受 "aliases": "別名一,別名二"
                obj.optString("aliases", "")
                    .split(',', '、')
                    .forEach { add(it) }
            }
        }
        return cleaned(
            SnippetEntry(
                id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                trigger = obj.optString("trigger", ""),
                aliases = aliases,
                content = obj.optString("content", ""),
                updatedAtEpochMs = obj.optLong("updatedAtEpochMs", nowMs()),
            )
        )
    }

    /** 清理欄位；觸發詞或內容為空時回傳 null。內容只去頭尾空白，中間多行原樣保留。 */
    private fun cleaned(entry: SnippetEntry): SnippetEntry? {
        val trigger = normalizePhrase(entry.trigger)
        val content = entry.content.trim()
        if (trigger.isEmpty() || content.isEmpty()) return null
        val triggerKey = normalizeKey(trigger)
        val aliases = entry.aliases
            .map { normalizePhrase(it) }
            .filter { it.isNotEmpty() && normalizeKey(it) != triggerKey }
            .distinctBy { normalizeKey(it) }
        return entry.copy(trigger = trigger, aliases = aliases, content = content)
    }

    private fun hasDuplicateKey(entry: SnippetEntry, others: List<SnippetEntry>): Boolean {
        val keys = (listOf(entry.trigger) + entry.aliases).mapTo(mutableSetOf()) { normalizeKey(it) }
        return others.any { other ->
            (listOf(other.trigger) + other.aliases).any { normalizeKey(it) in keys }
        }
    }

    private fun SnippetEntry.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("trigger", trigger)
        .put("aliases", JSONArray(aliases))
        .put("content", content)
        .put("updatedAtEpochMs", updatedAtEpochMs)

    private fun save(entries: List<SnippetEntry>) {
        file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        val root = JSONObject()
            .put("format", EXPORT_FORMAT)
            .put("version", EXPORT_VERSION)
            .put("snippets", JSONArray().apply { entries.forEach { put(it.toJson()) } })
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(root.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(root.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        const val EXPORT_FORMAT = "sayit-snippets"
        const val EXPORT_VERSION = 1
        const val MAX_IMPORT_BYTES = 2 * 1024 * 1024
        const val MAX_IMPORT_ENTRIES = 1000

        fun normalizePhrase(value: String): String =
            value.trim().replace(Regex("\\s+"), " ")

        fun normalizeKey(value: String): String = normalizePhrase(value).lowercase()
    }
}
