package com.bytelog.app.data.remote

import java.io.IOException
import java.util.UUID

// Data the app passes around: photo estimates, chat, goals, water, family.

/** A photographed meal as the AI sees it. */
data class PhotoMealEstimate(
    val summary: String,
    val confidence: String,
    val confidenceReason: String?,
    val items: List<PhotoMealItem>,
    val questions: List<String> = emptyList(),
    /** Who made the estimate, e.g. "Claude". */
    val estimatedBy: String? = null,
    /** A note shown with the estimate, e.g. when a fallback made it. */
    val fallbackNote: String? = null
)

data class PhotoMealItem(
    val name: String,
    val canonicalName: String?,
    val grams: Float,
    val portion: String?,
    val calories: Float,
    val protein: Float,
    val carbs: Float,
    val fat: Float,
    val fiber: Float = 0f,
    val confidence: String = "medium",
    /** The model's other guesses for this food (a different food, or a different portion), best first. */
    val alternatives: List<PhotoMealItem> = emptyList(),
    /** A few words on why the model thinks so ("looks like brown rice"). */
    val reason: String? = null
)

@kotlinx.serialization.Serializable
data class FoodPhotoEstimateResult(
    val mealSummary: String,
    val calories: Float,
    val protein: Float,
    val carbs: Float,
    val fat: Float,
    val fiber: Float = 0f,
    val servingSize: Float = 100f,
    val servingUnit: String = "g"
)

@kotlinx.serialization.Serializable
data class ChatAskUserPrompt(
    val question: String? = null,
    val options: List<String> = emptyList(),
    val mode: String? = null
)

@kotlinx.serialization.Serializable
data class ChatMessageInput(
    val role: String,
    val content: String,
    val imageBase64: String? = null
)

data class ChatMessageOutput(
    val id: String = UUID.randomUUID().toString(),
    val role: String = "assistant",
    val content: String,
    val imageBase64: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val action: String? = null,
    val executedTools: List<String> = emptyList(),
    val askUserPrompt: ChatAskUserPrompt? = null,
    /** Pages the web research assistant used. */
    val webSources: List<com.bytelog.app.research.WebSource> = emptyList(),
    /** True for answers from the web research assistant. */
    val viaWeb: Boolean = false,
    /** A meal plan in the answer, which the user can add to their Planned list. */
    val mealPlan: com.bytelog.app.data.repository.MealPlanDraft? = null,
    /** Set once that plan has been added. */
    val planAdded: Boolean = false,
    /** Changes to the plan in the answer, which the user can apply. */
    val planEdit: com.bytelog.app.data.repository.PlanEditDraft? = null,
    /** Those changes as they read, against the plan when the answer came. */
    val planEditLines: List<com.bytelog.app.data.repository.PlanChangeLine> = emptyList(),
    /** Set once the changes have been applied (and cleared again by an undo). */
    val planEditApplied: Boolean = false,
    /** The web assistant's note of what it did with the user's data, sent back as history (not shown). */
    val actionNote: String? = null
)

@kotlinx.serialization.Serializable
data class ChatHistoryItem(
    val id: String,
    val message_type: String,
    val content: String,
    val created_at: String? = null
)

@kotlinx.serialization.Serializable
data class AdaptiveTdeeResult(
    val tdee: Float,
    val confidence: String = "LOW",
    val weightTrend: Float? = null,
    val isFallback: Boolean = false,
    val fallbackReason: String? = null,
    val avgIntake: Float? = null,
    val daysOfData: Int = 0,
    val weightChangeKg: Float? = null,
    val dailyWeightChangeKg: Float? = null,
    val weightChangeCalories: Float? = null,
    val rawTdee: Float? = null,
    val wasClamped: Boolean = false
)

@kotlinx.serialization.Serializable
data class UserMacroGoals(
    val calories: Float,
    val protein: Float,
    val carbs: Float,
    val fat: Float,
    val waterGoalMl: Float = 2000f
)

/**
 * Runs a request so that cancelling the coroutine also cancels the request: a search for letters already typed
 * past stops using the network instead of finishing in the background.
 */
internal suspend fun okhttp3.Call.await(): okhttp3.Response = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : okhttp3.Callback {
        override fun onFailure(call: okhttp3.Call, e: IOException) { cont.resumeWith(Result.failure(e)) }
        override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
            cont.resume(response) { _, r, _ -> r.close() }
        }
    })
}

/**
 * Someone who shares their diary with the signed-in user. [permissions] are the flags the
 * member granted (can_manage_diary, can_view_reports, ...); [accessEnds] is the end date of a time-limited grant.
 */
data class FamilyMember(
    val userId: String,
    val name: String,
    val email: String?,
    val permissions: Map<String, Boolean>,
    val accessEnds: String? = null,
    val badge: com.bytelog.app.data.family.FamilyBadge? = null,
    val relation: String = ""
) {
    /** What to call them: their name, else the start of their email. */
    val displayName: String get() = name.ifBlank { email?.substringBefore('@').orEmpty() }.ifBlank { "Family member" }
    val initial: String get() = displayName.trim().firstOrNull()?.uppercase() ?: "?"

    /** Can add and change things in their diary (needed to share a meal with them). */
    val canWriteDiary: Boolean get() = permissions["can_manage_diary"] == true

    /** In the user's family: family members share everything (diary, adding food, foods & recipes). */
    val isFamily: Boolean get() = permissions["is_family"] == true

    /** The user may use their foods, meals and recipes (always for family). */
    val canUseFoods: Boolean get() = isFamily || permissions["can_use_foods"] == true

    /** Can read their diary. Allowed with diary management or report viewing. */
    val canViewDiary: Boolean get() = canWriteDiary || permissions["can_view_reports"] == true
}
