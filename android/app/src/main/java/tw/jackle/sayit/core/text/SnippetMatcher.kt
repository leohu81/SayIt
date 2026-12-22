package tw.jackle.sayit.core.text

import tw.jackle.sayit.core.storage.SnippetEntry

/**
 * 語音短語比對：整句就是觸發詞（或別名）才命中。
 * 先正規化（去空白／標點／符號、轉小寫）並剝掉「輸入」這類命令前綴，
 * 精確命中優先，其次才是容忍聽錯一兩個字的模糊比對；同分不猜，回傳 null。
 */
object SnippetMatcher {
    // 長的排前面，避免「請輸入」先被「輸入」剝掉一半
    private val COMMAND_PREFIXES = listOf("請輸入", "請貼上", "請打上", "輸入", "貼上", "打上")

    fun normalize(text: String): String =
        text.lowercase().filter { it.isLetterOrDigit() }

    fun stripCommandPrefix(normalized: String): String {
        for (prefix in COMMAND_PREFIXES) {
            val normalizedPrefix = normalize(prefix)
            if (normalized.startsWith(normalizedPrefix) && normalized.length > normalizedPrefix.length) {
                return normalized.removePrefix(normalizedPrefix)
            }
        }
        return normalized
    }

    fun match(transcript: String, snippets: List<SnippetEntry>): SnippetEntry? {
        val spoken = stripCommandPrefix(normalize(transcript))
        if (spoken.isEmpty() || snippets.isEmpty()) return null

        val keysByEntry = snippets.map { entry ->
            entry to (listOf(entry.trigger) + entry.aliases).map { normalize(it) }.filter { it.isNotEmpty() }
        }

        val exact = keysByEntry.filter { (_, keys) -> spoken in keys }.map { it.first }
        if (exact.size == 1) return exact.single()
        if (exact.size > 1) return null

        var best: SnippetEntry? = null
        var bestDistance = Int.MAX_VALUE
        var tied = false
        for ((entry, keys) in keysByEntry) {
            val distance = keys.mapNotNull { key ->
                val threshold = fuzzyThreshold(key.codePointCount(0, key.length))
                if (threshold == 0) null
                else editDistance(spoken, key).takeIf { it in 1..threshold }
            }.minOrNull() ?: continue
            when {
                distance < bestDistance -> {
                    best = entry
                    bestDistance = distance
                    tied = false
                }
                distance == bestDistance -> tied = true
            }
        }
        return if (tied) null else best
    }

    /** 把觸發詞與別名放進 Whisper 提示，提高短句辨識率（上限約 800 bytes，比照詞庫）。 */
    fun buildWhisperPrompt(snippets: List<SnippetEntry>): String {
        val prefix = "Important Vocabulary: "
        var bytes = prefix.length
        val terms = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        for (entry in snippets) {
            for (term in listOf(entry.trigger) + entry.aliases) {
                if (!seen.add(term.lowercase())) continue
                val next = bytes + term.toByteArray().size + if (terms.isEmpty()) 0 else 2
                if (next > 800) continue
                terms += term
                bytes = next
            }
        }
        return if (terms.isEmpty()) "" else terms.joinToString(", ", prefix)
    }

    private fun fuzzyThreshold(triggerLength: Int): Int = when {
        triggerLength <= 3 -> 0
        triggerLength <= 6 -> 1
        else -> 2
    }

    private fun editDistance(a: String, b: String): Int {
        val left = a.codePoints().toArray()
        val right = b.codePoints().toArray()
        var previous = IntArray(right.size + 1) { it }
        for (i in left.indices) {
            val current = IntArray(right.size + 1)
            current[0] = i + 1
            for (j in right.indices) {
                val substitution = previous[j] + if (left[i] == right[j]) 0 else 1
                current[j + 1] = minOf(previous[j + 1] + 1, current[j] + 1, substitution)
            }
            previous = current
        }
        return previous[right.size]
    }
}
