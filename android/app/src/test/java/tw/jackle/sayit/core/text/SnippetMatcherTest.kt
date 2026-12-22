package tw.jackle.sayit.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.jackle.sayit.core.storage.SnippetEntry

class SnippetMatcherTest {
    private val address = SnippetEntry(
        id = "address",
        trigger = "我的地址",
        aliases = listOf("家裡地址"),
        content = "台北市南港區範例路 1 號",
    )
    private val company = SnippetEntry(
        id = "company",
        trigger = "公司地址",
        content = "台北市信義區範例路 2 號",
    )
    private val snippets = listOf(address, company)

    @Test
    fun normalizeStripsWhitespacePunctuationAndCase() {
        assertEquals("我的地址", SnippetMatcher.normalize(" 我的 地址。"))
        assertEquals("myaddress", SnippetMatcher.normalize("My Address!"))
        assertEquals("", SnippetMatcher.normalize("，。！？"))
    }

    @Test
    fun stripCommandPrefixOnlyWhenRemainderNonEmpty() {
        assertEquals("我的地址", SnippetMatcher.stripCommandPrefix("請輸入我的地址"))
        assertEquals("我的地址", SnippetMatcher.stripCommandPrefix("貼上我的地址"))
        assertEquals("輸入", SnippetMatcher.stripCommandPrefix("輸入"))
        assertEquals("我的地址", SnippetMatcher.stripCommandPrefix("我的地址"))
    }

    @Test
    fun exactTriggerAndAliasMatch() {
        assertEquals(address, SnippetMatcher.match("我的地址。", snippets))
        assertEquals(address, SnippetMatcher.match("家裡地址", snippets))
        assertEquals(company, SnippetMatcher.match("請輸入公司地址", snippets))
    }

    @Test
    fun fuzzyMatchToleratesOneWrongCharacter() {
        // 「我的地址」4 字，容忍聽錯 1 字
        assertEquals(address, SnippetMatcher.match("我的地只", snippets))
        // 差 2 字就超過門檻
        assertNull(SnippetMatcher.match("我的地只啊", snippets))
    }

    @Test
    fun shortTriggerRequiresExactMatch() {
        val short = SnippetEntry(id = "short", trigger = "地址", content = "範例")
        assertEquals(short, SnippetMatcher.match("地址", listOf(short)))
        assertNull(SnippetMatcher.match("地只", listOf(short)))
    }

    @Test
    fun longTriggerToleratesTwoWrongCharacters() {
        val long = SnippetEntry(id = "long", trigger = "我的銀行帳戶號碼", content = "範例")
        assertEquals(long, SnippetMatcher.match("我的銀行帳號號碼", listOf(long)))
        assertNull(SnippetMatcher.match("我的銀行帳號號瑪啊", listOf(long)))
    }

    @Test
    fun fuzzyTieReturnsNoMatch() {
        val a = SnippetEntry(id = "a", trigger = "我的地址是", content = "甲")
        val b = SnippetEntry(id = "b", trigger = "我的地址啊", content = "乙")
        // 與兩邊都差 1 字，不猜
        assertNull(SnippetMatcher.match("我的地址喔", listOf(a, b)))
    }

    @Test
    fun noMatchForUnrelatedOrEmptySpeech() {
        assertNull(SnippetMatcher.match("今天天氣很好", snippets))
        assertNull(SnippetMatcher.match("", snippets))
        assertNull(SnippetMatcher.match("我的地址", emptyList()))
    }

    @Test
    fun whisperPromptContainsTriggersAndAliasesWithinCap() {
        val prompt = SnippetMatcher.buildWhisperPrompt(snippets)
        assertTrue(prompt.contains("我的地址"))
        assertTrue(prompt.contains("家裡地址"))
        assertTrue(prompt.contains("公司地址"))
        assertEquals("", SnippetMatcher.buildWhisperPrompt(emptyList()))

        val many = (1..200).map { SnippetEntry(id = "$it", trigger = "觸發詞第${it}號範例", content = "x") }
        assertTrue(SnippetMatcher.buildWhisperPrompt(many).toByteArray().size <= 800)
    }
}
