package com.bytelog.app.research

import kotlinx.serialization.json.JsonObject

/** The assistant's tools for the user's own data: their food library, diary, goals and the rest. */
interface ToolBackend {
    suspend fun listTools(): Result<List<ToolSpec>>
    suspend fun call(name: String, args: JsonObject): Result<ToolOutput>
}

data class ToolOutput(val text: String, val isError: Boolean)
