package com.bytelog.app.data.repository

import com.bytelog.app.data.remote.ChatMessageOutput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * The assistant chat. Every question goes to the user's own AI provider (their API key), which works on the phone's
 * data through [toolBackend]. The conversation is kept on the phone.
 */
class ChatRepository(
    private val foodRepository: FoodRepository,
    private val appScope: CoroutineScope,
    private val settingsRepository: SettingsRepository? = null,
    private val toolBackend: com.bytelog.app.research.ToolBackend,
    private val webFetcher: com.bytelog.app.research.WebFetcher = com.bytelog.app.research.WebFetcher(),
    private val providerHttp: com.bytelog.app.research.ProviderHttp = com.bytelog.app.research.ProviderHttp(),
    /** Replaces the AI providers' web address (tests). */
    private val providerBaseUrl: String? = null,
    /** Where meal plans from the assistant are added. */
    private val planRepository: PlanRepository? = null,
    private val today: () -> LocalDate = { LocalDate.now() },
    private val clock: () -> java.time.LocalTime = { java.time.LocalTime.now() },
    private val appName: String = "Salt",
    /** Where the conversation is kept between launches (text only; photos are not stored). */
    private val historyFile: java.io.File? = null,
    /** Logs plain requests ("2 eggs for breakfast") from saved foods on the phone, without the AI. */
    private val quickLog: com.bytelog.app.assistant.QuickLogRouter? = null,
    /** Optional recipe builder backend so the assistant can read, check, and save recipes + check pantry gaps. */
    private val family: com.bytelog.app.data.family.FamilyRepository? = null,
    private val accountId: () -> String? = { null },
    private val recipeBackend: com.bytelog.app.research.RecipeBackend? = null,
) {
    private val _messages = MutableStateFlow<List<ChatMessageOutput>>(emptyList())
    val messages: StateFlow<List<ChatMessageOutput>> = _messages.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /** What the web research assistant is doing right now ("Searching the web: …"). */
    private val _researchStatus = MutableStateFlow<String?>(null)
    val researchStatus: StateFlow<String?> = _researchStatus.asStateFlow()

    /** The web assistant's answer as it's being written (null when nothing is streaming). */
    private val _streamingText = MutableStateFlow<String?>(null)
    val streamingText: StateFlow<String?> = _streamingText.asStateFlow()

    /** A change the web assistant wants to make; the chat shows it for approval. */
    private val _pendingAction = MutableStateFlow<com.bytelog.app.research.PendingAction?>(null)
    val pendingAction: StateFlow<com.bytelog.app.research.PendingAction?> = _pendingAction.asStateFlow()
    private var pendingDecision: kotlinx.coroutines.CompletableDeferred<Boolean>? = null

    /** The user's research settings (null when the repository has no settings). */
    val researchConfig: kotlinx.coroutines.flow.Flow<com.bytelog.app.research.ResearchConfig> =
        settingsRepository?.researchConfig ?: kotlinx.coroutines.flow.flowOf(com.bytelog.app.research.ResearchConfig())

    fun resolvePendingAction(approved: Boolean) {
        pendingDecision?.complete(approved)
    }

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val initialWelcomeMessage = ChatMessageOutput(
        id = "welcome",
        role = "assistant",
        content = "👋 Hi! I'm ${com.bytelog.app.Brand.ASSISTANT}, $appName's assistant.\n\nAsk me to log food (\"I had 2 eggs and toast for breakfast\"), log your weight, " +
            "look up nutrition on the web, or plan meals. Foods you've logged before are logged right here on your phone. For anything " +
            "else I use the AI provider and API key you set in Settings → Balaam's Donkey: your questions, and the diary details " +
            "needed to answer them, are sent to that provider. Changes to your diary ask you first.",
        createdAt = System.currentTimeMillis()
    )

    init {
        appScope.launch(Dispatchers.IO) {
            loadHistory()
            if (historyFile != null) {
                @OptIn(kotlinx.coroutines.FlowPreview::class)
                _messages.drop(1).debounce(500).collect { saveLocalHistory(it) }
            }
        }
    }

    private fun saveLocalHistory(list: List<ChatMessageOutput>) {
        val file = historyFile ?: return
        runCatching {
            val arr = org.json.JSONArray()
            list.filter { it.id != initialWelcomeMessage.id && it.content.isNotBlank() }.takeLast(200).forEach { m ->
                arr.put(org.json.JSONObject().put("id", m.id).put("role", m.role).put("content", m.content)
                    .put("createdAt", m.createdAt).put("viaWeb", m.viaWeb))
            }
            val tmp = java.io.File(file.path + ".tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(file)
        }
    }

    private fun readLocalHistory(): List<ChatMessageOutput> = runCatching {
        val file = historyFile?.takeIf { it.exists() } ?: return emptyList()
        val arr = org.json.JSONArray(file.readText())
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            ChatMessageOutput(
                id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() }, role = o.optString("role", "assistant"),
                content = o.optString("content"), createdAt = o.optLong("createdAt"), viaWeb = o.optBoolean("viaWeb"),
            )
        }
    }.getOrDefault(emptyList())

    suspend fun loadHistory() {
        if (_messages.value.isEmpty()) _messages.value = listOf(initialWelcomeMessage) + readLocalHistory()
    }

    suspend fun sendMessage(userText: String, imageBase64: String? = null, webResearch: Boolean = false) {
        val trimmed = userText.trim()
        if (trimmed.isBlank() && imageBase64.isNullOrBlank()) return
        if (_isLoading.value) return

        val displayContent = if (trimmed.isBlank() && !imageBase64.isNullOrBlank()) {
            "Analyze attached image"
        } else {
            trimmed
        }

        val userMessage = ChatMessageOutput(
            id = UUID.randomUUID().toString(),
            role = "user",
            content = displayContent,
            imageBase64 = imageBase64,
            createdAt = System.currentTimeMillis()
        )

        // Optimistically add user message
        val currentList = _messages.value.toMutableList()
        currentList.add(userMessage)
        _messages.value = currentList
        _isLoading.value = true
        _error.value = null

        // A photo goes to the assistant. Without one, the latest photo in the conversation stays available, so
        // "yes, add them all" can still use it.
        val photo = imageBase64?.takeIf { it.isNotBlank() }
            ?: currentList.dropLast(1).takeLast(RECENT_PHOTO_MESSAGES).lastOrNull { it.role == "user" && !it.imageBase64.isNullOrBlank() }?.imageBase64
        // Balaam's Donkey only does a quick local search for short, exact / very close saved-food logs.
        // Anything with a picture attached, anything more involved, or Web search goes straight to Claude.
        val owner = accountId()
        val request = com.bytelog.app.assistant.FamilyRequest.read(trimmed)?.takeIf {
            Regex("""(?i)\b(log|add|track|record|ate|had|drank|for my)\b|^\d""").containsMatchIn(trimmed)
        }
        val recipient = if (request == null) null else runCatching {
            val members = family?.members()?.getOrThrow() ?: error("Open Family to enable shared logging.")
            com.bytelog.app.data.family.resolveMember(members, request.who).also {
                check(it.canWriteDiary) { "You don't have permission to log for ${it.displayName}." }
            }
        }.getOrElse {
            _isLoading.value = false
            addAssistant(it.message ?: "I couldn't identify the recipient. Nothing logged.")
            return
        }
        val plan = if (!webResearch && photo.isNullOrBlank() && trimmed.isNotBlank() && trimmed.length <= 120) {
            runCatching { quickLog?.plan(request?.foodText ?: trimmed, today(), clock()) }.getOrNull()
        } else null
        if (plan != null && plan.complete) {
            logOnPhone(plan, recipient, owner)
            return
        }
        val question = trimmed.ifBlank { "(The user sent this photo.)" }
        val config = settingsRepository?.researchConfig?.first() ?: com.bytelog.app.research.ResearchConfig()
        if (plan != null && plan.misses.isNotEmpty() && !config.isConfigured) {
            _isLoading.value = false
            val missing = plan.misses.joinToString(", ") { "\"${it.food}\"" }
            addAssistant("I couldn't find $missing in your foods. Log it once from Add food (search, barcode or label), and " +
                "next time I can log it here. To look up new foods from chat, add an AI key in Settings → Balaam's Donkey.")
            return
        }
        runWebResearch(question, recipient = recipient, owner = owner, priorMessages = currentList.dropLast(1), images = listOfNotNull(photo?.let { it to "image/jpeg" }))
    }

    /** Logs [plan] from saved foods, asking first when the user wants that. No AI is involved. */
    private suspend fun logOnPhone(plan: com.bytelog.app.assistant.QuickLogPlan, recipient: com.bytelog.app.data.remote.FamilyMember?, owner: String?) {
        val destination = recipient?.let { "${it.displayName}’s ${plan.meal}" } ?: plan.meal
        val config = settingsRepository?.researchConfig?.first() ?: com.bytelog.app.research.ResearchConfig()
        val lines = plan.matches.map { plan.line(it) }
        val day = if (plan.date == today()) "" else " on ${plan.date}"
        try {
            val approved = !config.askBeforeWriting || askUser(com.bytelog.app.research.PendingAction(
                toolName = if (recipient == null) "salt_manage_food" else "salt_manage_family",
                summary = "Log ${if (lines.size == 1) "this" else "these ${lines.size} foods"} to $destination$day?",
                argsPreview = lines.joinToString("\n"),
                note = "Found in your foods on this phone.",
                items = lines,
            ))
            if (!approved) {
                addAssistant("Okay, I didn't log anything.")
                return
            }
            if (recipient != null) {
                val entries = plan.matches.map { match ->
                    val food = match.food
                    val n = match.servings.toFloat()
                    com.bytelog.app.data.local.model.FoodEntry(
                        id = UUID.randomUUID().toString(), foodId = food.id, foodName = food.name, brandName = food.brand,
                        mealTypeId = plan.meal.lowercase(), mealName = plan.meal, entryDate = plan.date.toString(),
                        quantity = food.servingSize * n, unit = food.servingUnit, calories = food.calories * n,
                        protein = food.protein * n, carbs = food.carbs * n, fat = food.fat * n
                    )
                }
                val outcome = requireNotNull(family).logTray(recipient.userId, entries) { owner != null && owner == accountId() }
                if (outcome.isSuccess) addAssistant("Logged to $destination$day.\n" + lines.joinToString("\n"), tools = listOf("salt_manage_family"))
                else addAssistant(outcome.exceptionOrNull()?.message ?: "Couldn't confirm the log for ${recipient.displayName}.")
                return
            }
            val done = mutableListOf<String>()
            val failed = mutableListOf<String>()
            for (m in plan.matches) {
                val args = kotlinx.serialization.json.buildJsonObject {
                    put("action", kotlinx.serialization.json.JsonPrimitive("log_food"))
                    put("food_id", kotlinx.serialization.json.JsonPrimitive(m.food.id))
                    put("quantity", kotlinx.serialization.json.JsonPrimitive(m.servings))
                    put("meal", kotlinx.serialization.json.JsonPrimitive(plan.meal))
                    put("date", kotlinx.serialization.json.JsonPrimitive(plan.date.toString()))
                }
                val out = toolBackend.call("salt_manage_food", args).getOrNull()
                if (out == null || out.isError) failed += m.food.name else done += out.text
            }
            val kcal = plan.matches.filter { it.food.name !in failed }.sumOf { it.calories }.roundToInt()
            val body = buildString {
                if (done.isNotEmpty()) {
                    append("✅ Logged to ${plan.meal}$day (${kcal} kcal):\n")
                    append(plan.matches.filter { it.food.name !in failed }.joinToString("\n") { "• " + plan.line(it) })
                }
                if (failed.isNotEmpty()) append(if (done.isEmpty()) "" else "\n\n").append("⚠️ Couldn't log: ${failed.joinToString(", ")}")
            }
            addAssistant(body, tools = if (done.isEmpty()) emptyList() else listOf("salt_manage_food"),
                actionNote = done.joinToString("\n").ifBlank { null })
        } finally {
            _isLoading.value = false
        }
    }

    /**
     * Answers with the web research assistant: the user's chosen model (their own API key) searches the web and
     * can use their data on the phone. Changes to their data need approval unless they turned that off.
     */
    private suspend fun runWebResearch(
        question: String,
        recipient: com.bytelog.app.data.remote.FamilyMember?,
        owner: String?,
        priorMessages: List<ChatMessageOutput>,
        images: List<Pair<String, String>> = emptyList(),
    ) {
        val settings = settingsRepository
        val config = settings?.researchConfig?.first() ?: com.bytelog.app.research.ResearchConfig()
        val provider = com.bytelog.app.research.ResearchFactory.provider(config, providerHttp, providerBaseUrl)
        if (provider == null) {
            _isLoading.value = false
            addAssistant("🔑 The assistant uses your own AI provider. Add an API key in Settings → Balaam's Donkey, then try again.", viaWeb = true)
            return
        }
        val agent = com.bytelog.app.research.ResearchAgent(
            provider = provider,
            data = if (recipient == null) toolBackend else com.bytelog.app.research.FamilyTools(toolBackend, recipient) {
                owner != null && owner == accountId()
            },
            search = com.bytelog.app.research.ResearchFactory.searchBackend(config, providerHttp, providerBaseUrl),
            fetcher = webFetcher,
            askBeforeWriting = config.askBeforeWriting,
            confirm = { action -> askUser(action) },
            onProgress = { _researchStatus.value = it },
            planReader = planRepository?.let { repo -> { repo.upcoming(today()) } },
            userContext = {
                listOfNotNull(researchContext(), recipient?.let { "Only log food for ${it.displayName} (member_id=${it.userId}) using salt_manage_family log_for_member." }).joinToString("\n")
            },
            onText = { _streamingText.value = it.ifEmpty { null } },
            appName = appName,
            recipeTools = recipeBackend?.takeIf { recipient == null }?.let { com.bytelog.app.research.RecipeTools(it) },
        )
        val history = researchHistory(priorMessages)

        _researchStatus.value = "Thinking…"
        val result = try {
            agent.run(history, question, images)
        } finally {
            _researchStatus.value = null
            _streamingText.value = null
            _pendingAction.value = null
            pendingDecision = null
            _isLoading.value = false
        }
        result.fold(
            onSuccess = { r ->
                val body = if (r.notice != null && r.text != r.notice) r.text + "\n\n_${r.notice}_" else r.text
                addAssistant(body, viaWeb = true, sources = r.sources, tools = r.toolsRun, plan = r.mealPlan,
                    actionNote = r.actionNote)
                r.planEdit?.let { edit ->
                    val last = _messages.value.last()
                    val withCard = withEdit(last, edit)
                    _messages.value = _messages.value.dropLast(1) + withCard
                }
            },
            onFailure = { e ->
                _error.value = e.message
                addAssistant("⚠️ ${e.message ?: "The web research assistant failed."}", viaWeb = true)
            }
        )
    }

    private suspend fun askUser(action: com.bytelog.app.research.PendingAction): Boolean {
        val decision = kotlinx.coroutines.CompletableDeferred<Boolean>()
        pendingDecision = decision
        _pendingAction.value = action
        return try {
            decision.await()
        } finally {
            _pendingAction.value = null
            pendingDecision = null
        }
    }

    private fun addAssistant(
        content: String,
        viaWeb: Boolean = false,
        sources: List<com.bytelog.app.research.WebSource> = emptyList(),
        tools: List<String> = emptyList(),
        plan: MealPlanDraft? = null,
        actionNote: String? = null
    ) {
        _messages.value = _messages.value + ChatMessageOutput(
            role = "assistant",
            content = content,
            executedTools = tools,
            webSources = sources,
            viaWeb = viaWeb,
            mealPlan = plan,
            actionNote = actionNote
        )
    }

    /**
     * The visible chat as history for the assistant. Its own earlier answers carry a note of what it did with the
     * user's data (tools and ids), so follow-ups like "make that 2 servings" can find the entry it logged.
     */
    private fun researchHistory(prior: List<ChatMessageOutput>): List<com.bytelog.app.research.ChatTurn> =
        prior.filter { it.id != "welcome" && it.content.isNotBlank() }.takeLast(HISTORY_MESSAGES).map {
            val note = it.actionNote?.takeIf { n -> it.role != "user" && n.isNotBlank() }
            com.bytelog.app.research.ChatTurn(
                fromUser = it.role == "user",
                text = if (note == null) it.content else it.content + "\n\n[Note for the assistant, not shown to the user. What I did with the user's data in this answer:\n" + note + "]"
            )
        }

    /**
     * What the assistant should know about the user right now: their local time and the meal it suggests, their
     * daily goals and what's left of them today. Read from the phone, so it costs no lookup.
     */
    private suspend fun researchContext(): String? {
        val now = clock()
        val day = today()
        return buildString {
            append("- Local time: ").append(now.format(DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US)))
                .append(". The meal that fits now: ").append(mealAt(now)).append(".\n")
            val settings = settingsRepository
            if (settings != null) {
                val kcal = settings.targetCalories.first(); val p = settings.targetProtein.first()
                val c = settings.targetCarbs.first(); val f = settings.targetFat.first()
                append("- Daily goals: ${kcal.roundToInt()} kcal, protein ${p.roundToInt()} g, carbs ${c.roundToInt()} g, fat ${f.roundToInt()} g.\n")
                val entries = runCatching { foodRepository.getEntriesForDate(day.toString()).first() }.getOrNull()
                    ?.filter { it.syncStatus != com.bytelog.app.data.local.model.FoodEntry.SYNC_STATUS_PENDING_DELETE }
                if (entries != null) {
                    val eK = entries.sumOf { it.calories.toDouble() }; val eP = entries.sumOf { it.protein.toDouble() }
                    val eC = entries.sumOf { it.carbs.toDouble() }; val eF = entries.sumOf { it.fat.toDouble() }
                    if (entries.isEmpty()) append("- Nothing logged yet today.\n")
                    else {
                        val meals = entries.groupBy { it.mealName }.entries.joinToString(", ") { (m, list) -> "$m (${list.size})" }
                        append("- Logged today: ${eK.roundToInt()} kcal, protein ${eP.roundToInt()} g, carbs ${eC.roundToInt()} g, fat ${eF.roundToInt()} g. Meals: $meals.\n")
                    }
                    append("- Left today: ${(kcal - eK).roundToInt()} kcal, protein ${(p - eP).roundToInt()} g, carbs ${(c - eC).roundToInt()} g, fat ${(f - eF).roundToInt()} g.\n")
                }
            }
            runCatching {
                val usual = foodRepository.mostUsedFoods(40).filter { it.useCount > 0 || it.isFavorite }
                if (usual.isNotEmpty()) {
                    append("- Their library has ${foodRepository.libraryCount()} foods. The ones they log most (reuse these, don't recreate them): ")
                    append(usual.joinToString("; ") { f -> f.name + (f.brand?.let { " ($it)" } ?: "") + " [food_id=${f.id}]" }).append(".\n")
                }
            }
        }.trim().ifEmpty { null }
    }

    private fun Double.roundToInt() = kotlin.math.round(this).toInt()
    private fun Float.roundToInt() = kotlin.math.round(this).toInt()

    /** An answer with its meal plan block (if any) read into a plan and taken out of the text. */
    /** An answer with its meal plan and plan changes (if any) read into cards and taken out of the text. */
    private suspend fun withPlan(m: ChatMessageOutput): ChatMessageOutput {
        if (m.role != "assistant" || planRepository == null) return m
        var out = m
        MealPlan.parse(out.content, today())?.let { plan -> out = out.copy(content = MealPlan.stripBlock(out.content), mealPlan = plan) }
        PlanEdits.parse(out.content, today())?.let { edit -> out = withEdit(out.copy(content = PlanEdits.stripBlock(out.content)), edit) }
        return out
    }

    private suspend fun withEdit(m: ChatMessageOutput, edit: PlanEditDraft): ChatMessageOutput {
        val planned = runCatching { planRepository?.upcoming(today()) }.getOrNull().orEmpty()
        return m.copy(planEdit = edit, planEditLines = PlanEdits.describe(edit, planned))
    }

    /** What applying each message's plan changes did, for its undo. */
    private val appliedEdits = HashMap<String, AppliedPlanEdit>()

    /** Applies the plan changes in message [messageId]. Returns how many foods changed, or null if there were none. */
    suspend fun applyPlanEdit(messageId: String): Int? {
        val repo = planRepository ?: return null
        val msg = _messages.value.firstOrNull { it.id == messageId } ?: return null
        val edit = msg.planEdit ?: return null
        if (msg.planEditApplied) return 0
        val applied = repo.applyEdit(edit, today())
        appliedEdits[messageId] = applied
        _messages.value = _messages.value.map { if (it.id == messageId) it.copy(planEditApplied = true) else it }
        return applied.count
    }

    /** Undoes [applyPlanEdit] for the message. */
    suspend fun undoPlanEdit(messageId: String) {
        val repo = planRepository ?: return
        val applied = appliedEdits.remove(messageId) ?: return
        repo.undoEdit(applied)
        _messages.value = _messages.value.map { if (it.id == messageId) it.copy(planEditApplied = false) else it }
    }

    /** Adds the meal plan in message [messageId] to the Planned list. Returns a summary, or null if there's none. */
    suspend fun addPlan(messageId: String): String? {
        val repo = planRepository ?: return null
        val msg = _messages.value.firstOrNull { it.id == messageId } ?: return null
        val plan = msg.mealPlan ?: return null
        if (msg.planAdded) return MealPlan.summary(plan)
        repo.addPlan(plan)
        _messages.value = _messages.value.map { if (it.id == messageId) it.copy(planAdded = true) else it }
        return MealPlan.summary(plan)
    }

    suspend fun editAndResend(targetMessageId: String, newText: String, newImageBase64: String? = null, webResearch: Boolean = false) {
        val current = _messages.value.toMutableList()
        val index = current.indexOfFirst { it.id == targetMessageId }
        if (index != -1) {
            // Drop target message and all subsequent messages to branch/retry conversation
            val trimmedList = current.subList(0, index)
            _messages.value = trimmedList.toList()
        }
        sendMessage(newText, newImageBase64, webResearch)
    }

    companion object {
        /** How many recent messages the web assistant sees as history. */
        const val HISTORY_MESSAGES = 16
        /** How far back a photo still counts as "the photo" for the assistant's food tools. */
        const val RECENT_PHOTO_MESSAGES = 6

        /** The meal that usually fits [time]. */
        fun mealAt(time: java.time.LocalTime): String = when {
            time.isBefore(java.time.LocalTime.of(4, 0)) -> "Snacks"
            time.isBefore(java.time.LocalTime.of(10, 30)) -> "Breakfast"
            time.isBefore(java.time.LocalTime.of(14, 30)) -> "Lunch"
            time.isBefore(java.time.LocalTime.of(17, 0)) -> "Snacks"
            time.isBefore(java.time.LocalTime.of(21, 0)) -> "Dinner"
            else -> "Snacks"
        }
    }

    suspend fun clearHistory(): Boolean {
        _isLoading.value = true
        historyFile?.delete()
        _isLoading.value = false
        _messages.value = listOf(initialWelcomeMessage)
        _error.value = null
        return true
    }
}
