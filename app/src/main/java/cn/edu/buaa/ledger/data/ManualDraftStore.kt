package cn.edu.buaa.ledger.data

import android.content.Context
import cn.edu.buaa.ledger.domain.EntryDraft
import org.json.JSONObject

internal class ManualDraftStore(context: Context) {
    private val preferences = context.getSharedPreferences("manual_entry", Context.MODE_PRIVATE)

    fun read(): EntryDraft? {
        val value = preferences.getString("draft", null) ?: return null
        return runCatching {
            val json = JSONObject(value)
            EntryDraft(
                id = json.getString("id"), amount = json.getString("amount"),
                date = json.getString("date"), type = json.getString("type"),
                category = json.getString("category"), note = json.getString("note"),
                customCategory = json.optString("customCategory"),
                transactionTime = json.optString("transactionTime"),
                transactionZone = json.optString("transactionZone")
            )
        }.getOrNull()
    }

    fun save(draft: EntryDraft) {
        val value = JSONObject()
            .put("id", draft.id).put("amount", draft.amount).put("date", draft.date)
            .put("type", draft.type).put("category", draft.category).put("note", draft.note)
            .put("customCategory", draft.customCategory)
            .put("transactionTime", draft.transactionTime).put("transactionZone", draft.transactionZone)
            .toString()
        if (preferences.getString("draft", null) != value) {
            preferences.edit().putString("draft", value).apply()
        }
    }

    fun clear() {
        if (preferences.contains("draft")) preferences.edit().remove("draft").apply()
    }

    internal fun clearForReset() {
        check(preferences.edit().remove("draft").commit()) { "无法清除记账草稿，重新打开应用后将重试。" }
    }
}
