package tw.jackle.sayit.core.storage

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class ClipboardEntry(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val isPinned: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("text", text)
        put("isPinned", isPinned)
        put("timestampMs", timestampMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): ClipboardEntry? {
            val text = obj.optString("text").trim()
            if (text.isEmpty()) return null
            val id = obj.optString("id").ifEmpty { UUID.randomUUID().toString() }
            val isPinned = obj.optBoolean("isPinned", false)
            val time = obj.optLong("timestampMs", System.currentTimeMillis())
            return ClipboardEntry(id = id, text = text, isPinned = isPinned, timestampMs = time)
        }
    }
}

class ClipboardStore(
    private val file: File,
    private val maxItems: Int = 30,
) {
    fun list(): List<ClipboardEntry> {
        if (!file.exists()) return defaultClips()
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val arr = root.optJSONArray("clips") ?: return defaultClips()
            val result = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    ClipboardEntry.fromJson(obj)?.let { add(it) }
                }
            }
            if (result.isEmpty()) defaultClips() else result
        } catch (_: Exception) {
            defaultClips()
        }
    }

    fun listPinned(): List<ClipboardEntry> = list().filter { it.isPinned }

    fun add(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val current = list().toMutableList()

        // 如果已存在相同的內容，將其提到最頂端
        val existingIndex = current.indexOfFirst { it.text == trimmed }
        if (existingIndex >= 0) {
            val existing = current.removeAt(existingIndex)
            current.add(0, existing.copy(timestampMs = System.currentTimeMillis()))
        } else {
            val entry = ClipboardEntry(text = trimmed, timestampMs = System.currentTimeMillis())
            current.add(0, entry)
        }

        // 保留 pinned 項目與最新 maxItems 筆非 pinned 項目
        val pinned = current.filter { it.isPinned }
        val unpinned = current.filterNot { it.isPinned }.take(maxItems)
        save((pinned + unpinned).sortedByDescending { it.timestampMs })
        return true
    }

    fun togglePin(id: String) {
        val current = list().toMutableList()
        val index = current.indexOfFirst { it.id == id }
        if (index >= 0) {
            current[index] = current[index].copy(isPinned = !current[index].isPinned)
            save(current)
        }
    }

    fun remove(id: String) {
        val current = list().filterNot { it.id == id }
        save(current)
    }

    fun clearAll() {
        val pinned = list().filter { it.isPinned }
        save(pinned)
    }

    fun save(entries: List<ClipboardEntry>) {
        try {
            file.parentFile?.mkdirs()
            val root = JSONObject().apply {
                put("clips", JSONArray().apply { entries.forEach { put(it.toJson()) } })
            }
            file.writeText(root.toString(2), Charsets.UTF_8)
        } catch (_: Exception) { }
    }

    private fun defaultClips(): List<ClipboardEntry> {
        return listOf(
            ClipboardEntry(text = "certain dri 止汗膏"),
            ClipboardEntry(text = "礁溪「四季映湯」"),
            ClipboardEntry(text = "https://gnn.gamer.com.tw/detail.php?sn=316835"),
            ClipboardEntry(text = "美樂家蒸健康三層料理鍋 16L"),
            ClipboardEntry(text = "Ledge LOW LACE UP"),
        )
    }
}
