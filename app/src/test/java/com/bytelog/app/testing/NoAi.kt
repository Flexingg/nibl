package com.bytelog.app.testing

import com.bytelog.app.data.remote.ChatMessageInput
import com.bytelog.app.data.remote.ChatMessageOutput
import com.bytelog.app.data.remote.DiaryAi
import com.bytelog.app.data.remote.FoodPhotoEstimateResult
import com.bytelog.app.data.remote.PhotoMealEstimate

/** No AI provider set up: every request fails, as it does in the app before a key is added. */
object NoAi : DiaryAi {
    private fun <T> none(): Result<T> = Result.failure(IllegalStateException("No AI provider"))
    override suspend fun estimateMealPhoto(images: List<Pair<String, String>>, note: String?): Result<PhotoMealEstimate> = none()
    override suspend fun estimateFoodPhoto(base64: String, mimeType: String, description: String?): Result<FoodPhotoEstimateResult> = none()
    override suspend fun scanNutritionLabel(imageBase64: String, mimeType: String): Result<com.bytelog.app.data.remote.LabelScan> = none()
    override suspend fun sendChatMessage(messages: List<ChatMessageInput>): Result<ChatMessageOutput> = none()
}

