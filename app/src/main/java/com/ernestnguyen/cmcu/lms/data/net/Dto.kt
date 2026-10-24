package com.ernestnguyen.cmcu.lms.data.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Canvas LMS shapes, trimmed to what the app shows. Requests ask for string ids, as the website's scripts do.

@Serializable
data class LmsUser(val id: String, val name: String? = null)

/** A course card from the dashboard: the student's current courses, as the website's home page lists them. */
@Serializable
data class Course(
    val id: String,
    /** "Khoa học dữ liệu-1-1-26(N01).LT/LT+TH": the subject, then the class section. */
    val originalName: String? = null,
    val shortName: String? = null,
    /** "INFO3020-1-1-26(N01)". */
    val courseCode: String? = null,
)

/** The course an assignment belongs to, as `include[]=course` adds it. */
@Serializable
data class CourseRef(val id: String, val name: String? = null)

@Serializable
data class Assignment(
    val id: String,
    val name: String? = null,
    @SerialName("course_id") val courseId: String = "",
    /** HTML. */
    val description: String? = null,
    /** An ISO-8601 instant. */
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("points_possible") val pointsPossible: Double? = null,
    /** "online_upload", "online_text_entry", "online_url", "online_quiz", "discussion_topic", "on_paper", "none", … */
    @SerialName("submission_types") val submissionTypes: List<String> = emptyList(),
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("locked_for_user") val lockedForUser: Boolean = false,
    @SerialName("lock_explanation") val lockExplanation: String? = null,
    val submission: Submission? = null,
    val course: CourseRef? = null,
)

/** The student's own submission, as `include[]=submission` adds it. */
@Serializable
data class Submission(
    /** "unsubmitted", "submitted", "pending_review" or "graded". */
    @SerialName("workflow_state") val workflowState: String? = null,
    @SerialName("submitted_at") val submittedAt: String? = null,
    /** Null until the teacher posts the grade. */
    val score: Double? = null,
    val grade: String? = null,
    val late: Boolean = false,
    val missing: Boolean = false,
    val excused: Boolean = false,
)

@Serializable
data class Module(
    val id: String,
    val name: String? = null,
    @SerialName("items_count") val itemsCount: Int = 0,
    /** Left out when the module has too many items to inline; [itemsCount] still says how many. */
    val items: List<ModuleItem>? = null,
    /** "locked", "unlocked", "started" or "completed". */
    val state: String? = null,
)

@Serializable
data class ModuleItem(
    val id: String,
    val title: String? = null,
    /** "File", "Page", "Assignment", "Quiz", "Discussion", "SubHeader", "ExternalUrl" or "ExternalTool". */
    val type: String = "",
    /** The file's, assignment's, quiz's or discussion's own id. */
    @SerialName("content_id") val contentId: String? = null,
    @SerialName("page_url") val pageUrl: String? = null,
    @SerialName("external_url") val externalUrl: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    val indent: Int = 0,
    @SerialName("content_details") val details: ContentDetails? = null,
)

@Serializable
data class ContentDetails(
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("locked_for_user") val lockedForUser: Boolean = false,
)

@Serializable
data class WikiPage(
    val title: String? = null,
    /** HTML. */
    val body: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    @SerialName("locked_for_user") val lockedForUser: Boolean = false,
    @SerialName("lock_explanation") val lockExplanation: String? = null,
)

@Serializable
data class LmsFile(
    val id: String,
    @SerialName("display_name") val displayName: String? = null,
    val filename: String? = null,
    @SerialName("content-type") val contentType: String? = null,
    /** A signed download link; empty while the file is locked. */
    val url: String? = null,
    val size: Long? = null,
    @SerialName("lock_explanation") val lockExplanation: String? = null,
)
