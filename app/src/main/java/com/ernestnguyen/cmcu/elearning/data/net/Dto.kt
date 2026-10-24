package com.ernestnguyen.cmcu.elearning.data.net

import kotlinx.serialization.Serializable

// E-Learning's API shapes, trimmed to what the app shows. Every answer comes wrapped as {error, data, status, statusText}.

@Serializable
data class ElearningUser(val id: String = "", val email: String? = null)

/** What signing in answers with. The API also sets the refresh token as a cookie. */
@Serializable
data class AuthResult(val accessToken: String, val user: ElearningUser? = null)

@Serializable
data class RefreshResult(val accessToken: String? = null)

/** A course the student is enrolled in, as the website's "My courses" lists them. */
@Serializable
data class ElearningCourse(
    val id: Int,
    /** "GENE1003-1-1-26(N02)": the subject code, then the class section. */
    val code: String,
    /** "Chủ nghĩa xã hội khoa học-1-1-26(N02).EL". */
    val title: String = "",
)

/** A course's outline: weekly sections of lessons, a few items each, with the student's progress through them. */
@Serializable
data class CourseDetail(
    val id: Int,
    val code: String,
    val title: String = "",
    /** Percent of the graded items done. */
    val progress: Double = 0.0,
    /** The website shows a locked course's outline but won't open anything in it. */
    val isLocked: Boolean = false,
    val sections: List<Section> = emptyList(),
)

@Serializable
data class Section(
    val sectionId: Int,
    /** "Tuần 1 (14/09\t- 20/09/2026)", tab and all. */
    val title: String = "",
    val isPublished: Boolean = true,
    /** Each graded item only opens once the one before it is done. */
    val sequentialLearning: Boolean = false,
    val openCondition: OpenCondition? = null,
    /** Extensions: later windows for the students listed. */
    val reOpenConditions: List<ReOpenCondition>? = null,
    val lessons: List<Lesson> = emptyList(),
)

@Serializable
data class OpenCondition(
    val activeTime: TimeWindow? = null,
    /** Ids of the sections to finish first. */
    val prerequisite: List<String>? = null,
)

/** When something is open. Either end can be missing, or a far-off stand-in like 0001-01-01 or 9999-12-31. */
@Serializable
data class TimeWindow(val openDate: String? = null, val closeDate: String? = null)

@Serializable
data class ReOpenCondition(val reActiveTime: TimeWindow? = null, val userEmails: List<String> = emptyList())

@Serializable
data class Lesson(val lessonId: Int, val title: String = "", val isPublished: Boolean = true, val items: List<LessonItem> = emptyList())

@Serializable
data class LessonItem(
    val itemId: String,
    val title: String = "",
    /** See [com.ernestnguyen.cmcu.elearning.data.ItemKind]. */
    val type: Int = -1,
    /** Counts toward the course's progress. Only these get locked. */
    val hasGrading: Boolean = false,
    val isCompleted: Boolean = false,
    val isPublished: Boolean = true,
    val progress: ItemProgress? = null,
    val activeTime: TimeWindow? = null,
    val reOpenConditions: List<ReOpenCondition>? = null,
    /** 0 means the quiz isn't scored. */
    val scoringStrategy: Int? = null,
    /** What leaving a started quiz does; see [com.ernestnguyen.cmcu.elearning.data.ExitBehavior]. */
    val exitBehavior: Int? = null,
    val maxScore: Double? = null,
    /** Scores stay hidden until then. */
    val openAnswerTime: String? = null,
)

@Serializable
data class ItemProgress(
    val progress: Double = 0.0,
    val isCompleted: Boolean = false,
    val score: Double? = null,
    /** See [com.ernestnguyen.cmcu.elearning.data.ScoringStatus]. */
    val scoringStatus: Int? = null,
)

/** One item's content, as its page loads it. */
@Serializable
data class ItemContent(
    val itemId: String = "",
    val type: Int = -1,
    /** A lecture's slide folder on the static host; an article's Lexical editor state, as JSON. */
    val content: String? = null,
    /** Where a lecture was left off: the slide's index. */
    val metaData: String? = null,
    /** False while it's locked to the student. */
    val viewable: Boolean = true,
)
