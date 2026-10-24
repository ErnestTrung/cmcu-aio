package com.ernestnguyen.cmcu.edux.data

import com.ernestnguyen.cmcu.edux.data.net.LessonDocument

/**
 * How far the student is through one tutor's slides. EduX only records a pass on slides with
 * questions (videos and question-free slides never get one), so only those slides count.
 */
data class LessonProgress(val passed: Int, val total: Int) {
    val isFinished: Boolean get() = total > 0 && passed >= total
    val fraction: Float get() = if (total == 0) 0f else passed.toFloat() / total
}

fun List<LessonDocument>.progress(): LessonProgress {
    val graded = filter { it.hasQuestions }
    return LessonProgress(passed = graded.count { it.isCompleted }, total = graded.size)
}

/**
 * Where "Continue lesson" picks up: the first slide still to pass, backed up over the unmarked
 * videos and question-free slides just before it, since the student likely hasn't seen those yet.
 * Null once every slide with questions is passed; a lesson with none starts from the top.
 */
fun List<LessonDocument>.resumeIndex(): Int? {
    if (none { it.hasQuestions }) return if (isEmpty()) null else 0
    var index = indexOfFirst { it.hasQuestions && !it.isCompleted }
    if (index < 0) return null
    while (index > 0 && !this[index - 1].hasQuestions && !this[index - 1].isCompleted) index--
    return index
}
