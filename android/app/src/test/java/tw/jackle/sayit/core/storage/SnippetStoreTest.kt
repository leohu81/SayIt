package tw.jackle.sayit.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SnippetStoreTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun newStore(name: String = "snippets.json"): SnippetStore =
        SnippetStore(File(tempFolder.root, name), nowMs = { 1_760_000_000_000L })

    @Test
    fun addListUpdateRemoveRoundTrip() {
        val store = newStore()
        assertTrue(store.add("我的地址", listOf("家裡地址"), "台北市南港區範例路 1 號"))
        assertEquals(1, store.list().size)
        val entry = store.list().single()
        assertEquals("我的地址", entry.trigger)
        assertEquals(listOf("家裡地址"), entry.aliases)

        assertTrue(store.update(entry.id, "住家地址", emptyList(), "新內容"))
        val updated = store.list().single()
        assertEquals(entry.id, updated.id)
        assertEquals("住家地址", updated.trigger)
        assertEquals("新內容", updated.content)

        store.remove(entry.id)
        assertTrue(store.list().isEmpty())
        // 重新讀檔也要是空的（有真的寫入）
        assertTrue(newStore().list().isEmpty())
    }

    @Test
    fun blankTriggerOrContentRejected() {
        val store = newStore()
        assertFalse(store.add("", emptyList(), "內容"))
        assertFalse(store.add("  ", emptyList(), "內容"))
        assertFalse(store.add("我的地址", emptyList(), ""))
        assertFalse(store.add("我的地址", emptyList(), "  \n "))
        assertTrue(store.list().isEmpty())
    }

    @Test
    fun duplicateTriggerOrAliasRejected() {
        val store = newStore()
        assertTrue(store.add("我的地址", listOf("家裡地址"), "內容一"))
        // 觸發詞重複（正規化後相同：多餘空白）
        assertFalse(store.add(" 我的地址 ", emptyList(), "內容二"))
        // 新觸發詞撞到既有別名
        assertFalse(store.add("家裡地址", emptyList(), "內容二"))
        // 新別名撞到既有觸發詞
        assertFalse(store.add("公司地址", listOf("我的地址"), "內容二"))
        assertEquals(1, store.list().size)

        // 編輯自己時保留原觸發詞可以，改成別人的不行
        assertTrue(store.add("公司地址", emptyList(), "內容二"))
        val company = store.list().first { it.trigger == "公司地址" }
        assertTrue(store.update(company.id, "公司地址", listOf("辦公室"), "內容二改"))
        assertFalse(store.update(company.id, "我的地址", emptyList(), "內容二改"))
    }

    @Test
    fun multilineContentPreservedVerbatim() {
        val store = newStore()
        val content = "台北市南港區範例路 1 號\n電話：0912-345-678\n\n備註：管理室代收"
        assertTrue(store.add("我的地址", emptyList(), "  $content\n"))
        assertEquals(content, newStore().list().single().content)
    }

    @Test
    fun aliasCleanupDropsBlankAndTriggerDuplicates() {
        val store = newStore()
        assertTrue(store.add("我的地址", listOf("", " 我的地址 ", "家裡地址", "家裡地址"), "內容"))
        assertEquals(listOf("家裡地址"), store.list().single().aliases)
    }

    @Test
    fun exportIsSimpleEditableArrayAndImportUpdatesByTrigger() {
        val source = newStore("source.json")
        assertTrue(source.add("我的地址", listOf("家裡地址"), "地址內容\n第二行"))
        assertTrue(source.add("公司地址", emptyList(), "公司內容"))
        val exported = source.exportJson()

        // 匯出是簡單陣列：只有 trigger / aliases / content，沒有 id、時間戳、format 包裝
        val arr = org.json.JSONArray(exported)
        assertEquals(2, arr.length())
        val first = arr.getJSONObject(0)
        assertEquals(setOf("trigger", "aliases", "content"), first.keys().asSequence().toSet())

        val target = newStore("target.json")
        assertTrue(target.add("我的地址", emptyList(), "既有內容"))
        val result = target.importJson(exported)
        assertEquals(1, result.added)
        assertEquals(1, result.updated)
        assertEquals(0, result.skipped)
        assertEquals(2, target.list().size)
        // 同觸發詞以匯入內容更新（手改匯出檔再匯入的工作流）
        val mine = target.list().first { it.trigger == "我的地址" }
        assertEquals("地址內容\n第二行", mine.content)
        assertEquals(listOf("家裡地址"), mine.aliases)
    }

    @Test
    fun importAcceptsSingleObjectAndOptionalAliases() {
        val store = newStore()
        val single = store.importJson(
            """{"trigger":"我的地址","aliases":[],"content":"台北市南港區範例路 1 號"}"""
        )
        assertEquals(1, single.added)
        assertEquals("台北市南港區範例路 1 號", store.list().single().content)

        // aliases 可省略，也可寫逗號分隔字串；同觸發詞再匯入是更新
        val updated = store.importJson(
            """[{"trigger":"我的地址","content":"新地址"},{"trigger":"公司","aliases":"辦公室,公司地址","content":"公司內容"}]"""
        )
        assertEquals(1, updated.added)
        assertEquals(1, updated.updated)
        assertEquals("新地址", store.list().first { it.trigger == "我的地址" }.content)
        assertEquals(listOf("辦公室", "公司地址"), store.list().first { it.trigger == "公司" }.aliases)
    }

    @Test
    fun importStillAcceptsLegacyBackupFormat() {
        val store = newStore()
        val result = store.importJson(
            """{"format":"sayit-snippets","version":1,"exportedAt":"2026-12-20T00:00:00Z","snippets":[{"id":"abc","trigger":"我的地址","aliases":[],"content":"舊格式內容","updatedAtEpochMs":1}]}"""
        )
        assertEquals(1, result.added)
        assertEquals("舊格式內容", store.list().single().content)
    }

    @Test
    fun backupExportKeepsFullFormatAndImportsBack() {
        val source = newStore("source.json")
        assertTrue(source.add("我的地址", listOf("家裡地址"), "地址內容"))
        val backup = source.exportBackupJson()
        val root = org.json.JSONObject(backup)
        assertEquals("sayit-snippets", root.getString("format"))
        assertTrue(root.getJSONArray("snippets").getJSONObject(0).has("id"))

        val target = newStore("target.json")
        val result = target.importJson(backup)
        assertEquals(1, result.added)
        assertEquals("地址內容", target.list().single().content)
    }

    @Test
    fun importSkipsAliasCollisionsAndInvalidEntries() {
        val store = newStore()
        assertTrue(store.add("我的地址", listOf("家裡地址"), "內容一"))
        val result = store.importJson(
            """[{"trigger":"家裡地址","content":"撞別名"},{"trigger":"","content":"空觸發"},{"trigger":"公司","content":"公司內容"}]"""
        )
        assertEquals(1, result.added)
        assertEquals(0, result.updated)
        assertEquals(2, result.skipped)
        assertEquals(2, store.list().size)
    }

    @Test
    fun importRejectsWrongFormat() {
        val store = newStore()
        val failure = runCatching {
            store.importJson("""{"format":"sayit-dictionary","version":1,"snippets":[]}""")
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        val garbage = runCatching { store.importJson("not json") }.exceptionOrNull()
        assertTrue(garbage is IllegalArgumentException)
    }
}
