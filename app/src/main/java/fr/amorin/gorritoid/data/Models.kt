package fr.amorin.gorritoid.data

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val gerritTimeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSSSSS")

/** Gerrit timestamps are UTC, "2024-01-02 03:04:05.000000000". */
object GerritTimeSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("GerritTime", PrimitiveKind.STRING)
    override fun deserialize(decoder: Decoder): Instant =
        LocalDateTime.parse(decoder.decodeString(), gerritTimeFormat).toInstant(ZoneOffset.UTC)

    override fun serialize(encoder: Encoder, value: Instant) =
        encoder.encodeString(gerritTimeFormat.format(value.atOffset(ZoneOffset.UTC)))
}

typealias GerritTime = @Serializable(with = GerritTimeSerializer::class) Instant

@Serializable
data class AccountInfo(
    @SerialName("_account_id") val accountId: Int = 0,
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
    val email: String = "",
    val username: String = "",
) {
    val label: String
        get() = displayName.ifEmpty { name.ifEmpty { username.ifEmpty { email.ifEmpty { "unknown" } } } }
}

@Serializable
data class ApprovalInfo(
    @SerialName("_account_id") val accountId: Int = 0,
    val name: String = "",
    @SerialName("display_name") val displayName: String = "",
    val email: String = "",
    val username: String = "",
    val value: Int = 0,
) {
    val account get() = AccountInfo(accountId, name, displayName, email, username)
}

@Serializable
data class LabelInfo(
    val optional: Boolean = false,
    val approved: AccountInfo? = null,
    val rejected: AccountInfo? = null,
    val recommended: AccountInfo? = null,
    val disliked: AccountInfo? = null,
    val blocking: Boolean = false,
    val all: List<ApprovalInfo> = emptyList(),
    val values: Map<String, String> = emptyMap(),
)

@Serializable
data class AttentionSetInfo(
    val account: AccountInfo = AccountInfo(),
    val reason: String = "",
)

@Serializable
data class CommitInfo(
    val commit: String = "",
    val subject: String = "",
    val message: String = "",
)

@Serializable
data class FileInfo(
    val status: String = "M",
    val binary: Boolean = false,
    @SerialName("old_path") val oldPath: String = "",
    @SerialName("lines_inserted") val linesInserted: Int = 0,
    @SerialName("lines_deleted") val linesDeleted: Int = 0,
)

@Serializable
data class DiffContent(
    val a: List<String>? = null,
    val b: List<String>? = null,
    val ab: List<String>? = null,
    val skip: Int = 0,
)

@Serializable
data class DiffInfo(
    @SerialName("change_type") val changeType: String = "",
    val binary: Boolean = false,
    val content: List<DiffContent> = emptyList(),
)

@Serializable
data class RevisionInfo(
    @SerialName("_number") val number: Int = 0,
    val created: GerritTime? = null,
    val uploader: AccountInfo = AccountInfo(),
    val commit: CommitInfo? = null,
    val files: Map<String, FileInfo> = emptyMap(),
)

@Serializable
data class ChangeMessageInfo(
    val id: String = "",
    val author: AccountInfo? = null,
    val date: GerritTime? = null,
    val message: String = "",
    val tag: String = "",
    @SerialName("_revision_number") val revisionNumber: Int = 0,
)

@Serializable
data class SubmitRequirementResultInfo(
    val name: String = "",
    val status: String = "",
)

@Serializable
data class ChangeInfo(
    val id: String = "",
    val project: String = "",
    val branch: String = "",
    val topic: String = "",
    @SerialName("attention_set") val attentionSet: Map<String, AttentionSetInfo> = emptyMap(),
    val hashtags: List<String> = emptyList(),
    val subject: String = "",
    val status: String = "",
    val created: GerritTime? = null,
    val updated: GerritTime? = null,
    val submitted: GerritTime? = null,
    val submitter: AccountInfo? = null,
    val starred: Boolean = false,
    val submittable: Boolean = false,
    val insertions: Int = 0,
    val deletions: Int = 0,
    @SerialName("unresolved_comment_count") val unresolvedCommentCount: Int = 0,
    @SerialName("_number") val number: Int = 0,
    val owner: AccountInfo = AccountInfo(),
    val labels: Map<String, LabelInfo> = emptyMap(),
    @SerialName("permitted_labels") val permittedLabels: Map<String, List<String>> = emptyMap(),
    val reviewers: Map<String, List<AccountInfo>> = emptyMap(),
    val messages: List<ChangeMessageInfo> = emptyList(),
    @SerialName("current_revision") val currentRevision: String = "",
    val revisions: Map<String, RevisionInfo> = emptyMap(),
    @SerialName("submit_requirements") val submitRequirements: List<SubmitRequirementResultInfo> = emptyList(),
    @SerialName("_more_changes") val moreChanges: Boolean = false,
    @SerialName("is_private") val isPrivate: Boolean = false,
    @SerialName("work_in_progress") val workInProgress: Boolean = false,
) {
    val currentRevisionInfo: RevisionInfo? get() = revisions[currentRevision]
    val key: String get() = changeId(project, number)
}

@Serializable
data class CommentRange(
    @SerialName("start_line") val startLine: Int = 0,
    @SerialName("start_character") val startCharacter: Int = 0,
    @SerialName("end_line") val endLine: Int = 0,
    @SerialName("end_character") val endCharacter: Int = 0,
)

@Serializable
data class ContextLine(
    @SerialName("line_number") val lineNumber: Int = 0,
    @SerialName("context_line") val text: String = "",
)

@Serializable
data class CommentInfo(
    @SerialName("patch_set") val patchSet: Int = 0,
    val id: String = "",
    val path: String = "",
    val side: String = "",
    val line: Int = 0,
    val range: CommentRange? = null,
    @SerialName("in_reply_to") val inReplyTo: String = "",
    /** The change message this comment was posted with. */
    @SerialName("change_message_id") val changeMessageId: String = "",
    val message: String = "",
    val updated: GerritTime? = null,
    val author: AccountInfo? = null,
    val unresolved: Boolean = false,
    @SerialName("context_lines") val context: List<ContextLine> = emptyList(),
)

@Serializable
data class CommentInput(
    val path: String? = null,
    val side: String? = null,
    val line: Int? = null,
    val range: CommentRange? = null,
    @SerialName("in_reply_to") val inReplyTo: String? = null,
    val message: String,
    val unresolved: Boolean? = null,
)

@Serializable
data class ReviewInput(
    val message: String? = null,
    val labels: Map<String, Int>? = null,
    val comments: Map<String, List<CommentInput>>? = null,
)
