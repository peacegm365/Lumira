package io.github.qingying.presentation

/** IDs, rather than translated labels, are persisted so order survives upgrades. */
enum class AppTab(val title: String) {
    HOME("推荐"), FEATURED("精选"), FRIENDS("朋友"), MESSAGES("消息"), PROFILE("我"),
    FOLLOWING("关注"), SEARCH("搜索"), COLLECTION("收藏");

    companion object {
        val defaults = listOf(HOME, FEATURED, FRIENDS, MESSAGES, PROFILE)
        val navigationTabs = defaults

        fun decode(value: String?): List<AppTab> = (if (value == "HOME,FRIENDS,MESSAGES,PROFILE") null else value).orEmpty().split(',')
            .mapNotNull { id -> entries.firstOrNull { it.name == id } }
            .filter { it in navigationTabs }.distinct().take(5).ifEmpty { defaults }

        fun visible(tabs: List<AppTab>, loggedIn: Boolean): List<AppTab> = tabs.filter {
            it in navigationTabs && (loggedIn || it !in listOf(FRIENDS, MESSAGES))
        }.ifEmpty { listOf(PROFILE) }

        /** Web navigation keeps the curated/featured tab. */
        fun visibleForSource(tabs: List<AppTab>, loggedIn: Boolean): List<AppTab> = visible(tabs, loggedIn)

        fun encode(tabs: List<AppTab>) = tabs.joinToString(",") { it.name }

        fun decodeOrder(value: String?, tabs: List<AppTab>): List<AppTab> = (value.orEmpty().split(',')
            .mapNotNull { id -> entries.firstOrNull { it.name == id } } + tabs + navigationTabs).filter { it in navigationTabs }.distinct()

        fun toggle(tabs: List<AppTab>, tab: AppTab): List<AppTab> = when {
            tab !in navigationTabs -> tabs
            tab in tabs && tabs.size > 1 -> tabs - tab
            tab !in tabs && tabs.size < 5 -> tabs + tab
            else -> tabs
        }

        /** Put a distant destination next to the outgoing page for a one-page spring transition. */
        fun adjacentOrder(tabs: List<AppTab>, from: AppTab, target: AppTab): List<AppTab> {
            val start = tabs.indexOf(from)
            val end = tabs.indexOf(target)
            if (start < 0 || end < 0 || kotlin.math.abs(end - start) <= 1) return tabs
            val neighbor = start + if (end > start) 1 else -1
            return tabs.toMutableList().apply { this[neighbor] = target; this[end] = tabs[neighbor] }
        }

        fun move(tabs: List<AppTab>, tab: AppTab, offset: Int): List<AppTab> {
            val from = tabs.indexOf(tab)
            val to = from + offset
            if (from < 0 || to !in tabs.indices) return tabs
            return tabs.toMutableList().apply { add(to, removeAt(from)) }
        }
    }
}
