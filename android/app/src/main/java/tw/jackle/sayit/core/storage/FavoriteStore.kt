package tw.jackle.sayit.core.storage

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class FavoriteEntry(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String? = null,
    val mainText: String,
    val subText: String? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        description?.let { put("description", it) }
        put("mainText", mainText)
        subText?.let { put("subText", it) }
        put("updatedAtEpochMs", updatedAtEpochMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): FavoriteEntry? {
            val title = obj.optString("title", obj.optString("mainText")).trim()
            val mainText = obj.optString("mainText", title).trim()
            if (mainText.isEmpty() && title.isEmpty()) return null
            val id = obj.optString("id").ifEmpty { UUID.randomUUID().toString() }
            val description = obj.optString("description", "").trim().ifEmpty { null }
            val subText = obj.optString("subText", "").trim().ifEmpty { null }
            val time = obj.optLong("updatedAtEpochMs", System.currentTimeMillis())
            return FavoriteEntry(
                id = id,
                title = title.ifEmpty { mainText },
                description = description,
                mainText = mainText.ifEmpty { title },
                subText = subText,
                updatedAtEpochMs = time,
            )
        }
    }
}

class FavoriteStore(
    private val file: File,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    fun list(): List<FavoriteEntry> {
        if (!file.exists()) return defaultFavorites()
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val arr = root.optJSONArray("favorites") ?: return defaultFavorites()
            val result = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    FavoriteEntry.fromJson(obj)?.let { add(it) }
                }
            }
            if (result.isEmpty()) defaultFavorites() else result
        } catch (_: Exception) {
            defaultFavorites()
        }
    }

    fun add(title: String, description: String?, mainText: String, subText: String?): Boolean {
        // 標題為必要欄位；主文若留空則自動以標題代入
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return false
        val trimmedMain = mainText.trim().ifEmpty { trimmedTitle }
        val cleanDesc = description?.trim()?.ifEmpty { null }
        val cleanSub = subText?.trim()?.ifEmpty { null }
        val entry = FavoriteEntry(
            title = trimmedTitle,
            description = cleanDesc,
            mainText = trimmedMain,
            subText = cleanSub,
            updatedAtEpochMs = nowMs(),
        )
        val current = list()
        save(current + entry)
        return true
    }

    fun update(id: String, title: String, description: String?, mainText: String, subText: String?): Boolean {
        // 標題為必要欄位；主文若留空則自動以標題代入
        val trimmedTitle = title.trim()
        if (trimmedTitle.isEmpty()) return false
        val trimmedMain = mainText.trim().ifEmpty { trimmedTitle }
        val cleanDesc = description?.trim()?.ifEmpty { null }
        val cleanSub = subText?.trim()?.ifEmpty { null }
        val current = list()
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return false
        val updated = current.toMutableList()
        updated[index] = current[index].copy(
            title = trimmedTitle,
            description = cleanDesc,
            mainText = trimmedMain,
            subText = cleanSub,
            updatedAtEpochMs = nowMs(),
        )
        save(updated)
        return true
    }

    fun remove(id: String) {
        val current = list().filterNot { it.id == id }
        save(current)
    }

    fun save(entries: List<FavoriteEntry>) {
        try {
            file.parentFile?.mkdirs()
            val root = JSONObject().apply {
                put("favorites", JSONArray().apply { entries.forEach { put(it.toJson()) } })
            }
            file.writeText(root.toString(2), Charsets.UTF_8)
        } catch (_: Exception) { }
    }

    private fun defaultFavorites(): List<FavoriteEntry> {
        return listOf(
            FavoriteEntry(title = "Rosa", mainText = "Rosa"),
            FavoriteEntry(title = "Angelia", mainText = "Angelia"),
            FavoriteEntry(title = "Alex", mainText = "Alex"),
            FavoriteEntry(title = "載具條碼", mainText = "載具條碼"),
            FavoriteEntry(title = "Richart", description = "1129372", mainText = "Richart", subText = "1129372"),
            FavoriteEntry(title = "Cube", description = "0727593", mainText = "Cube", subText = "0727593"),
            FavoriteEntry(title = "UBear", description = "0333099", mainText = "UBear", subText = "0333099"),
        )
    }
}
