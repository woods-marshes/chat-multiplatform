package com.github.woodsmarshes.web.i18n

import kotlinx.browser.document

/**
 * Web-only copy for the article Trash and move-to-Trash flows. The shared Tiptap string bundle
 * does not know these keys, so they are translated here until the bundle is regenerated.
 */
private val trashZh =
    mapOf(
        "Trash" to "回收站",
        "Back to My articles" to "返回我的文章",
        "Empty trash" to "清空回收站",
        "Emptying…" to "正在清空…",
        "Articles in Trash are kept for 30 days, then permanently deleted automatically." to
            "回收站中的文章保留 30 天，到期后自动永久删除。",
        "Public links stop working immediately, and collaboration proposals are unavailable until the article is restored." to
            "公开链接会立即失效，协作提案在文章恢复前暂不可访问。",
        "The article will be permanently deleted automatically after 30 days." to "文章将在 30 天后自动永久删除。",
        "Loading Trash…" to "正在加载回收站…",
        "Could not load Trash. Try again." to "回收站加载失败，请重试。",
        "Could not load more Trash items. Try again." to "加载更多回收站文章失败，请重试。",
        "Trash is empty" to "回收站是空的",
        "Articles you move to Trash appear here and are permanently deleted automatically after 30 days." to
            "移入回收站的文章会显示在这里，并将在 30 天后自动永久删除。",
        "Untitled article" to "未命名文章",
        "Deleted {time}" to "删除于 {time}",
        "Expires {time}" to "到期 {time}",
        "{days} days left" to "剩余 {days} 天",
        "Less than 1 day left" to "不足 1 天",
        "Expiring soon" to "即将到期",
        "Expires today" to "今天到期",
        "Restore" to "恢复",
        "Restoring…" to "正在恢复…",
        "Delete forever" to "永久删除",
        "Deleting…" to "正在删除…",
        "Could not restore the article. Try again." to "恢复文章失败，请重试。",
        "“{title}” has expired and can no longer be restored. It has been removed from the list." to
            "“{title}”已超过 30 天保留期，无法恢复，已从列表移除。",
        "“{title}” is no longer in Trash. It has been removed from the list." to
            "“{title}”已不在回收站中，已从列表移除。",
        "Restored “{title}” to My articles." to "已将“{title}”恢复到“我的文章”。",
        "“{title}” permanently deleted." to "已永久删除“{title}”。",
        "Trash is already empty." to "回收站已经是空的。",
        "Trash emptied. {count} articles permanently deleted." to "回收站已清空，共永久删除 {count} 篇文章。",
        "Trash emptied. 1 article permanently deleted." to "回收站已清空，共永久删除 1 篇文章。",
        "Delete this article permanently?" to "永久删除这篇文章？",
        (
            "“{title}” will be permanently deleted and cannot be recovered. " +
                "Its version history, collaboration proposals, comments and images will also be removed."
        ) to
            "“{title}”将被永久删除，且无法恢复。文章的历史版本、协作提案、评论和图片也会一并移除。",
        "Empty Trash?" to "清空回收站？",
        (
            "Permanently delete all articles in Trash? This cannot be undone; " +
                "their version history, collaboration proposals, comments and images will also be removed."
        ) to
            "将永久删除回收站中的全部文章，且不可恢复；文章的历史版本、协作提案、评论和图片也会一并移除。",
        "Could not permanently delete the article. Try again." to "永久删除文章失败，请重试。",
        "Could not empty Trash. Try again." to "清空回收站失败，请重试。",
        "Move to Trash" to "移入回收站",
        "Move this article to Trash?" to "确定将这篇文章移入回收站吗？",
        "Article moved to Trash" to "文章已移入回收站",
        "It will be permanently deleted automatically after 30 days. You can restore it from Trash before then." to
            "文章将在 30 天后自动永久删除；在此之前可在回收站中恢复。",
        "View Trash" to "查看回收站",
        "Could not move the article to Trash. Try again." to "移入回收站失败，请重试。",
    )

private val englishLocale = Regex("^en(?:-|$)", RegexOption.IGNORE_CASE)

/** Mirrors articleText language selection while keeping new Trash copy local to web/src. */
fun trashText(key: String): String {
    val lang = document.documentElement?.getAttribute("lang").orEmpty()
    return if (englishLocale.containsMatchIn(lang)) key else trashZh[key] ?: key
}
