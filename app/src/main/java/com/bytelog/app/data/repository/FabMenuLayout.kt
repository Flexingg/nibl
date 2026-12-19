package com.bytelog.app.data.repository

/** The first four visible actions become large shortcuts. */
enum class FabAction(val key: String, val label: String, val hideable: Boolean = true) {
    SEARCH("search", "Search"),
    SCAN("scan", "Scan"),
    ASK("ask", com.bytelog.app.Brand.ASSISTANT),
    PHOTO("photo", "Picture"),
    FAMILY("family", "Family"),
    WATER("water", "Water"),
    WEIGHT("weight", "Weight"),
    REPORTS("reports", "Reports"),
    SETTINGS("settings", "Settings", hideable = false),
    IMPORT("import", "Import recipe");

    companion object {
        fun fromKey(key: String): FabAction? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The order of the + menu and which actions are hidden.
 * Stored as "settings,-family,ask" ("-" = hidden). Settings can't be hidden: the menu is its only way in.
 */
data class FabMenuLayout(val order: List<FabAction>, val hidden: Set<FabAction> = emptySet()) {
    val visible: List<FabAction> get() = order.filter { it !in hidden }

    fun move(from: Int, to: Int): FabMenuLayout {
        if (from !in order.indices || to !in order.indices || from == to) return this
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
            return FabMenuLayout(order, hidden)
        }
    }
}
