package com.bytelog.app.data.repository

/** The large cards and the smaller rows each have their own order. */
enum class FabAction(val key: String, val label: String, val hideable: Boolean = true) {
    SEARCH("search", "Search", hideable = false),
    PHOTO("photo", "Picture", hideable = false),
    SCAN("scan", "Scan", hideable = false),
    ASK("ask", "Donkey", hideable = false),
    FAMILY("family", "Family"),
    WATER("water", "Water"),
    WEIGHT("weight", "Weight"),
    REPORTS("reports", "Reports"),
    SETTINGS("settings", "Settings", hideable = false),
    IMPORT("import", "Import recipe");

    companion object {
        val primary = listOf(SEARCH, PHOTO, SCAN, ASK)
        fun fromKey(key: String): FabAction? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The order of the + menu and which actions are hidden.
 * Stored as "settings,-family,ask" ("-" = hidden). Settings can't be hidden: the menu is its only way in.
 */
@ConsistentCopyVisibility
data class FabMenuLayout private constructor(val order: List<FabAction>, val hidden: Set<FabAction> = emptySet()) {
    val visible: List<FabAction> get() = order.filter { it !in hidden }

    fun move(from: Int, to: Int): FabMenuLayout {
        if (from !in order.indices || to !in order.indices || from == to ||
            (order[from] in FabAction.primary) != (order[to] in FabAction.primary)) return this
        val list = order.toMutableList()
        list.add(to, list.removeAt(from))
        return copy(order = list)
    }

    fun toggle(action: FabAction, visible: Boolean): FabMenuLayout = when {
        !action.hideable -> this
        visible -> copy(hidden = hidden - action)
        else -> copy(hidden = hidden + action)
    }

    fun encode(): String = order.joinToString(",") { (if (it in hidden) "-" else "") + it.key }

    val isDefault: Boolean get() = this == DEFAULT

    companion object {
        val DEFAULT = FabMenuLayout(FabAction.entries.toList(), setOf(FabAction.IMPORT))

        /** Reads a stored order; unknown keys are dropped and actions added since it was saved go in at their default spot. */
        fun parse(raw: String?): FabMenuLayout {
            if (raw.isNullOrBlank() || raw == "settings,family,ask,import,photo,scan,search") return DEFAULT
            val order = mutableListOf<FabAction>()
            val hidden = mutableSetOf<FabAction>()
            raw.split(',').forEach { token ->
                val t = token.trim()
                val action = FabAction.fromKey(t.removePrefix("-")) ?: return@forEach
                if (action in order) return@forEach
                order += action
                if (t.startsWith("-") && action.hideable) hidden += action
            }
            FabAction.entries.forEachIndexed { i, a -> if (a !in order) order.add(i.coerceAtMost(order.size), a) }
            // Legacy saves mixed both groups. Keep their row order without reviving an old grid.
            val cards = order.take(FabAction.primary.size).takeIf { it.containsAll(FabAction.primary) }
                ?: FabAction.primary
            return FabMenuLayout(cards + order.filterNot { it in FabAction.primary }, hidden)
        }
    }
}
