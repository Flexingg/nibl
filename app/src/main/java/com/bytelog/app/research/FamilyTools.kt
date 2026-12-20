package com.bytelog.app.research

import com.bytelog.app.data.remote.FamilyMember
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Limit an explicitly addressed chat turn to the same member shown in its approval. */
internal class FamilyTools(
    private val delegate: ToolBackend,
    private val member: FamilyMember,
    private val active: () -> Boolean,
) : ToolBackend by delegate {
    private fun pinned(args: JsonObject) = JsonObject(args + ("member" to JsonPrimitive(member.userId)))

    override suspend fun describeChanges(name: String, args: JsonObject) =
        if (name == "salt_manage_family") delegate.describeChanges(name, pinned(args)) else null

    override suspend fun call(name: String, args: JsonObject): Result<ToolOutput> {
        if (!active()) return Result.failure(IllegalStateException("Account changed. Please start again."))
        if (ToolCatalog.isRead(name, args)) return delegate.call(name, args)
        if (name != "salt_manage_family" || args["action"] != JsonPrimitive("log_for_member")) {
            return Result.success(ToolOutput("Only log_for_member for ${member.displayName} is allowed on this request.", true))
        }
        return delegate.call(name, pinned(args))
    }
}
