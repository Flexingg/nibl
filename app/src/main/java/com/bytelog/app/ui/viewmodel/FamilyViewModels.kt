package com.bytelog.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bytelog.app.data.family.FamilyRepository
import com.bytelog.app.data.family.MemberDay
import com.bytelog.app.data.family.Share
import com.bytelog.app.data.family.ShareMode
import com.bytelog.app.data.family.ShareOutcome
import com.bytelog.app.data.local.model.FoodEntry
import com.bytelog.app.data.remote.FamilyMember
import com.bytelog.app.data.repository.FoodRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A member's calories today against their goal, for the family strip and cards. */
data class MemberToday(val calories: Float, val goal: Float?, val protein: Float = 0f, val carbs: Float = 0f, val fat: Float = 0f, val foods: List<String> = emptyList())

data class FamilyState(
    val loading: Boolean = true,
    val error: String? = null,
    val members: List<FamilyMember> = emptyList(),
    val revision: Long = 0,
    val owner: String? = null,
    val badge: com.bytelog.app.data.family.FamilyBadge? = null,
    val today: Map<String, MemberToday> = emptyMap(),
    /** The user grants access from the app (Google Play build): who they share their own diary with. */
    val managesShares: Boolean = false,
    val howToJoin: String = "",
    val myShares: List<com.bytelog.app.data.family.FamilyShare> = emptyList(),
    val shareError: String? = null,
    val sharing: Boolean = false,
    // Shared Cor925 Friends (same friends as Word & Gauntlet)
    val friendCode: String? = null,
    val friends: List<com.bytelog.app.data.family.Cor925Friend> = emptyList(),
    val incomingRequests: List<com.bytelog.app.data.family.Cor925FriendRequest> = emptyList(),
    val friendMessage: String? = null,
    val friendBusy: Boolean = false,
)

/** Everyone who shares their diary with the signed-in user, and today's numbers for each. Shared by all pages. */
class FamilyViewModel(
    private val repo: FamilyRepository,
    private val account: StateFlow<com.bytelog.app.cloud.Account?>? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(FamilyState(managesShares = repo.managesShares, howToJoin = repo.howToJoin))
    val state: StateFlow<FamilyState> = _state.asStateFlow()

    private var refreshJob: kotlinx.coroutines.Job? = null
    private var sharesJob: kotlinx.coroutines.Job? = null

    init {
        viewModelScope.launch { repo.logged.collect { refresh() } }
        if (account == null) {
            refresh()
        } else {
            viewModelScope.launch {
                account.map { it?.uid }.distinctUntilChanged().collect { uid ->
                    _state.value = FamilyState(owner = uid, managesShares = repo.managesShares, howToJoin = repo.howToJoin)
                    refresh()
                }
            }
        }
    }

    private fun loadShares() {
        sharesJob?.cancel()
        if (!repo.managesShares) return
        sharesJob = viewModelScope.launch {
            launch {
                repo.myShares()
                    .onSuccess { list -> _state.update { it.copy(myShares = list, shareError = null) } }
                    .onFailure { e -> _state.update { it.copy(shareError = e.message) } }
            }
            launch {
                repo.myFriendCode().onSuccess { code -> _state.update { it.copy(friendCode = code) } }
            }
            launch {
                repo.friends().onSuccess { list -> _state.update { it.copy(friends = list) } }
            }
            launch {
                repo.incomingRequests().onSuccess { list -> _state.update { it.copy(incomingRequests = list) } }
            }
        }
    }

    /** Lets [email] see the user's diary ([canWrite]: and add food to it). */
    fun addShare(email: String, canWrite: Boolean, onDone: (Boolean) -> Unit = {}) {
        _state.update { it.copy(sharing = true, shareError = null) }
        viewModelScope.launch {
            val r = repo.share(email, canWrite)
            _state.update { it.copy(sharing = false, shareError = r.exceptionOrNull()?.message) }
            onDone(r.isSuccess)
            loadShares()
        }
    }

    fun removeShare(email: String) {
        viewModelScope.launch {
            repo.unshare(email).onFailure { e -> _state.update { it.copy(shareError = e.message) } }
            loadShares()
        }
    }

    fun sendFriendRequest(code: String, onDone: (Boolean) -> Unit = {}) {
        _state.update { it.copy(friendBusy = true, friendMessage = null) }
        viewModelScope.launch {
            val r = repo.sendFriendRequest(code)
            _state.update {
                it.copy(
                    friendBusy = false,
                    friendMessage = r.fold({ "Friend request sent!" }, { e -> e.message ?: "Couldn't send request" }),
                )
            }
            onDone(r.isSuccess)
        }
    }

    fun acceptFriendRequest(req: com.bytelog.app.data.family.Cor925FriendRequest) {
        viewModelScope.launch {
            repo.acceptFriendRequest(req).onFailure { e -> _state.update { it.copy(friendMessage = e.message) } }
            refresh()
        }
    }

    fun declineFriendRequest(req: com.bytelog.app.data.family.Cor925FriendRequest) {
        viewModelScope.launch {
            repo.declineFriendRequest(req).onFailure { e -> _state.update { it.copy(friendMessage = e.message) } }
            loadShares()
        }
    }

    fun updateSaltGrants(friendUid: String, grants: com.bytelog.app.data.family.SaltFriendGrants) {
        // Optimistic update so switches feel instant
        _state.update { st ->
            st.copy(friends = st.friends.map { if (it.uid == friendUid) it.copy(myGrants = grants) else it })
        }
        viewModelScope.launch {
            repo.updateSaltGrants(friendUid, grants).onFailure { e ->
                _state.update { it.copy(friendMessage = e.message ?: "Couldn't update permissions") }
                loadShares()
            }
        }
    }

    fun removeFriend(friendUid: String) {
        viewModelScope.launch {
            repo.removeFriend(friendUid).onFailure { e -> _state.update { it.copy(friendMessage = e.message) } }
            refresh()
        }
    }

    fun setRelation(uid: String, value: String) {
        if (_state.value.owner != account?.value?.uid) return
        repo.relations?.set(uid, value)
        _state.update { s -> s.copy(members = s.members.map { m ->
            if (m.userId == uid) m.copy(relation = repo.relations?.get(uid).orEmpty()) else m
        }) }
    }

    suspend fun saveBadge(uid: String, badge: com.bytelog.app.data.family.FamilyBadge) =
        repo.saveBadge(uid, badge).onSuccess { _state.update { if (it.owner == uid) it.copy(badge = badge) else it } }

    fun refresh() {
        refreshJob?.cancel()
        sharesJob?.cancel()
        _state.update { it.copy(loading = true, error = null, shareError = null) }
        loadShares()
        refreshJob = viewModelScope.launch {
            val owner = _state.value.owner
            if (owner != null) launch {
                val badge = repo.badge(owner)
                _state.update { if (it.owner == owner) it.copy(badge = badge) else it }
            }
            repo.members()
                .onSuccess { members ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    _state.update { it.copy(loading = false, members = members, revision = it.revision + 1, today = emptyMap()) }
                    members.filter { it.canViewDiary }.forEach { m -> launch {
                        val badge = repo.badge(m.userId) ?: return@launch
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        _state.update { s -> s.copy(members = s.members.map { if (it.userId == m.userId) it.copy(badge = badge) else it }) }
                    } }
                    // Everyone's foods and recipes in the user's library, so search, logging and the assistant find them
                    launch { runCatching { repo.syncFamilyLibraries(members) } }
                    val totals = days(members, LocalDate.now().toString())
                    _state.update { it.copy(today = totals) }
                }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.message ?: "Couldn't load family") } }
        }
    }

    suspend fun days(members: List<FamilyMember>, date: String) = coroutineScope {
        members.filter { it.canViewDiary }.map { m ->
            async {
                repo.memberDay(m, date).getOrNull()?.let { day ->
                    m.userId to MemberToday(day.calories, day.goals?.calories, day.protein, day.carbs, day.fat,
                        day.entries.map { it.foodName })
                }
            }
        }.mapNotNull { it.await() }.toMap()
    }

    /** Shares one meal with family & friends; [onDone] gets what happened for each of them. */
    fun share(entries: List<FoodEntry>, shares: List<Share>, mode: ShareMode, onDone: (List<ShareOutcome>) -> Unit) {
        viewModelScope.launch {
            val outcomes = repo.shareMeal(entries, shares, mode)
            onDone(outcomes)
            refresh()
        }
    }

    /** Copies [entries] directly into [member]'s diary on [targetDate] and [targetMealName], scaled by [scale]. */
    fun copyEntriesToMember(
        member: FamilyMember,
        entries: List<FoodEntry>,
        targetDate: String,
        targetMealTypeId: String,
        targetMealName: String,
        scale: Float = 1f,
        onDone: (ShareOutcome) -> Unit,
    ) {
        viewModelScope.launch {
            val outcome = repo.copyEntriesToMember(member, entries, targetDate, targetMealTypeId, targetMealName, scale)
            onDone(outcome)
            if (outcome.ok) refresh()
        }
    }
}

/** What the "add food for them" sheet shows. [meals] are (id, name) of the user's meals. */
data class PickerState(
    val query: String = "",
    val results: List<com.bytelog.app.data.local.model.FoodItem> = emptyList(),
    val meals: List<Pair<String, String>> = emptyList(),
)

data class MemberState(
    val loading: Boolean = true,
    val error: String? = null,
    val member: FamilyMember? = null,
    val date: String = LocalDate.now().toString(),
    val day: MemberDay? = null,
    val week: List<Pair<String, Float?>> = emptyList()
)

/** One family member's diary, a day at a time. */
class MemberViewModel(
    private val repo: FamilyRepository,
    private val foodRepository: FoodRepository,
    private val userId: String,
    initialDate: String = LocalDate.now().toString()
) : ViewModel() {
    private val _state = MutableStateFlow(MemberState(date = initialDate))
    private var dayJob: kotlinx.coroutines.Job? = null
    val state: StateFlow<MemberState> = _state.asStateFlow()

    init { load() }

    fun setDate(date: String) { _state.update { it.copy(date = date, day = null, week = emptyList()) }; load() }
    fun shiftDay(days: Long) = setDate(LocalDate.parse(_state.value.date).plusDays(days).toString())

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        dayJob?.cancel()
        dayJob = viewModelScope.launch {
            val member = _state.value.member ?: repo.members().getOrNull()?.firstOrNull { it.userId == userId }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            if (member == null) {
                _state.update { it.copy(loading = false, error = "This person no longer shares their diary with you") }
                return@launch
            }
            _state.update { it.copy(member = member) }
            if (member.canViewDiary && member.badge == null) launch {
                val badge = repo.badge(userId) ?: return@launch
                _state.update { it.copy(member = member.copy(badge = badge)) }
            }
            val date = _state.value.date
            repo.memberDay(member, date)
                .onSuccess { day -> _state.update { if (it.date == date) it.copy(loading = false, day = day) else it } }
                .onFailure { e -> _state.update { if (it.date == date) it.copy(loading = false, day = null, error = e.message ?: "Couldn't load their diary") else it } }
            if (member.canViewDiary) {
                val week = repo.memberCalories(member, date)
                _state.update { if (it.date == date) it.copy(week = week) else it }
            }
        }
    }

    /** Copies one of their meals into the user's own diary today, onto the meal of the same name. */
    fun copyMealToMe(mealName: String, entries: List<FoodEntry>, onDone: (String) -> Unit) {
        viewModelScope.launch {
            val types = foodRepository.getAllMealTypes().first()
            val type = types.firstOrNull { it.name.trim().equals(mealName.trim(), ignoreCase = true) } ?: types.firstOrNull()
            val name = type?.name ?: mealName
            repo.copyToMe(entries, LocalDate.now().toString(), type?.id ?: mealName.lowercase(), name)
            onDone("Copied ${entries.size} item${if (entries.size == 1) "" else "s"} to your $name today")
        }
    }

    /** Imports their custom foods into the user's library when they've opted into sharing foods & recipes. */
    fun importTheirFoods(onDone: (String) -> Unit) {
        val member = _state.value.member ?: return
        viewModelScope.launch {
            repo.importMemberFoods(member).fold(
                onSuccess = { n -> onDone(if (n == 0) "No custom foods to import yet" else "Imported $n food${if (n == 1) "" else "s"} from ${member.displayName}") },
                onFailure = { e -> onDone(e.message ?: "Couldn't import foods") },
            )
        }
    }

    private val _picker = MutableStateFlow(PickerState())
    /** The "add food for them" sheet: library foods for what's typed, and the user's meals. */
    val picker: StateFlow<PickerState> = _picker.asStateFlow()
    private var pickerJob: kotlinx.coroutines.Job? = null

    /** Shows the user's library foods matching [query] (their most used when it's blank). */
    fun searchLibrary(query: String) {
        _picker.update { it.copy(query = query) }
        pickerJob?.cancel()
        pickerJob = viewModelScope.launch {
            if (_picker.value.meals.isEmpty()) {
                val meals = foodRepository.getAllMealTypes().first().map { it.id to it.name }
                _picker.update { it.copy(meals = meals) }
            }
            val q = query.trim()
            val foods = if (q.isEmpty()) foodRepository.mostUsedFoods(40) else {
                val words = com.bytelog.app.assistant.FoodMatcher.searchWords(q)
                val candidates = (if (words.isEmpty()) emptyList() else foodRepository.savedFoodsMatching(words)) + foodRepository.foodsNamed(q)
                com.bytelog.app.research.LibraryMatch.rank(q, candidates.distinctBy { it.id }, { it.name }, { it.brand }, { it.useCount }, { it.isFavorite })
                    .take(40).map { it.item }
            }
            _picker.update { if (it.query == query) it.copy(results = foods) else it }
        }
    }

    /** Logs [servings] of [food] into this member's diary on the day shown, on [meal] (id to name). */
    fun logForThem(food: com.bytelog.app.data.local.model.FoodItem, servings: Float, meal: Pair<String, String>, onDone: (String) -> Unit) {
        val member = _state.value.member ?: return
        viewModelScope.launch {
            val out = repo.logForMember(member, food, servings, _state.value.date, meal.first, meal.second)
            onDone(if (out.ok) "Added ${food.name} to ${member.displayName}'s ${meal.second}" else out.error ?: "Couldn't add it")
            if (out.ok) load()
        }
    }

    /** Removes an entry from a family member's diary when they've opted into `editDiary`. */
    fun deleteEntryForMember(entry: FoodEntry, onDone: (String) -> Unit) {
        val member = _state.value.member ?: return
        viewModelScope.launch {
            repo.deleteMemberEntry(member, entry.id).fold(
                onSuccess = {
                    onDone("Removed ${entry.foodName} from ${member.displayName}'s diary")
                    load()
                },
                onFailure = { e -> onDone(e.message ?: "Couldn't edit their diary") },
            )
        }
    }
}
