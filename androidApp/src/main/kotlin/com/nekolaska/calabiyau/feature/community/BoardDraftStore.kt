package com.nekolaska.calabiyau.feature.community

import com.nekolaska.calabiyau.R
import data.SharedJson
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
internal data class PendingBoardPost(
    val content: String,
    val authorName: String?,
    val actor: String,
    val replyToId: Long?,
    val requestId: String,
    val createdAt: Long,
    // Local draft owner is not necessarily the server's submitting identity.
    // null marks a pre-fix uncertain request whose transport identity is unknown.
    val submissionActor: String? = null,
    val targetBid: String? = null,
    val title: String? = null,
    val topic: String? = null
)

@Serializable
internal data class BoardDraft(
    val content: String = "",
    val replyToId: Long? = null,
    val replyToName: String? = null,
    val pending: PendingBoardPost? = null,
    val targetUnavailable: Boolean = false,
    val title: String = "",
    val topic: String? = null,
    val replyToWikiId: Long? = null
) {
    /** The guest nickname is shared across discussions. Changing it elsewhere is not a new post. */
    fun retryFor(threadId: Long?): PendingBoardPost? = pending?.takeIf {
        it.content == content.trim() && it.replyToId == (replyToId ?: threadId) &&
            it.title == title.trim().ifEmpty { null } && it.topic == topic
    }

    val replyTargetIssue: Int?
        get() = when {
            !targetUnavailable -> null
            pending != null -> R.string.account_reply_pending
            else -> R.string.account_reply_missing
        }
}

internal class DraftBlocked(val label: Int) : IllegalStateException()

/** Persist the payload and its key together, before starting network I/O. Never persist cookies. */
internal class BoardDraftStore(
    read: () -> String?,
    private val write: (String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val drafts = runCatching {
        SharedJson.decodeFromString<Map<String, BoardDraft>>(read() ?: "{}")
    }.getOrDefault(emptyMap()).toMutableMap()

    private var owner: String? = null
    val currentOwner: String? get() = owner
    fun useIdentity(identity: String?) { owner = identity }
    fun hasLegacyDraft(identity: String, threadId: Long?): Boolean {
        val draft = drafts["$identity:${threadId ?: 0L}"] ?: return false
        return draft.pending != null || draft.content.isNotEmpty()
    }
    private fun key(threadId: Long?) = "${checkNotNull(owner) { "发言身份未确认" }}:${threadId ?: 0L}"
    fun get(threadId: Long?) = owner?.let { drafts[key(threadId)] } ?: BoardDraft()

    fun edit(threadId: Long?, content: String, replyToId: Long? = get(threadId).replyToId,
             replyToName: String? = get(threadId).replyToName) {
        val old = get(threadId)
        val targetChanged = old.replyToId != replyToId
        put(threadId, old.copy(content = content, replyToId = replyToId, replyToName = replyToName,
            replyToWikiId = old.replyToWikiId.takeUnless { targetChanged },
            targetUnavailable = old.targetUnavailable && !targetChanged))
    }

    fun editPost(title: String, topic: String) = put(null, get(null).copy(title = title, topic = topic))

    /** Background refresh may invalidate a target, but must never rewrite an uncertain payload. */
    fun markTargetUnavailable(threadId: Long?) {
        val old = get(threadId)
        put(threadId, old.copy(targetUnavailable = true))
    }

    fun selectTarget(threadId: Long?, replyToId: Long?, replyToName: String?, replyToWikiId: Long? = null) {
        val old = get(threadId)
        put(threadId, old.copy(replyToId = replyToId, replyToName = replyToName,
            replyToWikiId = replyToWikiId, targetUnavailable = false))
    }

    fun prepare(threadId: Long?, authorName: String?, actor: String, submissionActor: String = actor,
                targetBid: String = "__public__"): PendingBoardPost {
        if (owner != actor) throw DraftBlocked(R.string.core_ui_changed_unsent)
        val draft = get(threadId)
        draft.replyTargetIssue?.let { throw DraftBlocked(it) }
        val content = draft.content.trim()
        val title = draft.title.trim().ifEmpty { null }
        val replyTo = if (threadId == null) null else draft.replyToId ?: threadId
        val previous = draft.pending
        if (previous != null && previous.content == content && previous.replyToId == replyTo) {
            val previousSubmission = previous.submissionActor
                ?: previous.actor.takeIf { it.startsWith("guest:") }
            if (previousSubmission != submissionActor) throw DraftBlocked(R.string.core_ui_pending)
        }
        draft.retryFor(threadId)?.let { retry ->
            if (retry.actor != actor || (retry.targetBid != null && retry.targetBid != targetBid))
                throw DraftBlocked(R.string.core_ui_pending)
            // Server retains deduplication records for seven days. Do not silently
            // resend an uncertain request after that guarantee expires.
            if (now() - retry.createdAt >= 7L * 24 * 60 * 60 * 1000) throw DraftBlocked(R.string.account_expired_draft)
            return retry
        }
        val pending = PendingBoardPost(content, authorName, actor, replyTo, UUID.randomUUID().toString(), now(), submissionActor, targetBid,
            title, draft.topic)
        put(threadId, draft.copy(pending = pending))
        return pending
    }

    fun acknowledge(threadId: Long?, requestId: String, actor: String? = owner, sent: Boolean = true) {
        val storedKey = "${actor ?: return}:${threadId ?: 0L}"
        val stored = drafts[storedKey] ?: return
        if (stored.pending?.requestId != requestId) return
        if (sent && stored.retryFor(threadId) != null) drafts.remove(storedKey)
        else drafts[storedKey] = stored.copy(pending = null)
        save()
    }

    private fun put(threadId: Long?, draft: BoardDraft) { drafts[key(threadId)] = draft; save() }
    private fun save() = write(SharedJson.encodeToString(drafts.toMap()))
}
