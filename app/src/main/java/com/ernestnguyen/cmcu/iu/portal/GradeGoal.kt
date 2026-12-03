package com.ernestnguyen.cmcu.iu.portal

import android.content.Context
import androidx.core.content.edit
import kotlin.math.roundToInt

/** A course's graded parts, by the portal's code, and their weight in percent: the same in every syllabus. */
enum class Component(val code: String, val weight: Int) {
    Attendance("CC", 5),
    SelfStudy("TUHOC", 5),
    Assignments("BT", 20),
    Midterm("KTGK", 20),
    FinalExam("THIKTHP", 50),
}

/** A grade to aim for, with the lowest final score (in tenths) that earns it. */
enum class Goal(val letter: String?, val minimumTenths: Int) {
    APlus("A+", 90),
    A("A", 85),
    BPlus("B+", 80),
    B("B", 70),
    CPlus("C+", 65),
    C("C", 55),
    DPlus("D+", 50),
    /** D, the lowest pass. */
    Pass(null, 40),
}

/** Where an unfinished course stands against a [Goal]. */
data class Projection(
    /** Every [Component], with the portal's score or null while ungraded. */
    val parts: List<Pair<Component, String?>>,
    /** Scores under codes outside [Component]; shown, but not counted. */
    val extras: List<ComponentScore>,
    /** The weighted average of the graded parts, rounded to 0.1; null when none is graded. */
    val average: Double?,
    /** The score every ungraded part needs for the goal, at least 0; null when every part is graded. */
    val need: Double?,
) {
    val reachable: Boolean get() = need == null || need <= 10.0
}

/** The e-learning courses' midterm, which counts as the usual one. */
private const val ELEARNING_MIDTERM = "KTGKE"

fun project(scores: List<ComponentScore>, goal: Goal): Projection {
    fun codeOf(score: ComponentScore) = if (score.name == ELEARNING_MIDTERM) Component.Midterm.code else score.name
    val parts = Component.entries.map { component ->
        component to scores.firstOrNull { codeOf(it) == component.code && it.score?.toDoubleOrNull() != null }?.score
    }
    // In tenths times percent, so rounding comes out exactly as the portal's (8.35 is 8.4).
    var earned = 0
    var graded = 0
    for ((component, score) in parts) {
        val tenths = score?.toDoubleOrNull()?.times(10)?.roundToInt() ?: continue
        earned += component.weight * tenths
        graded += component.weight
    }
    val missing = 100 - graded
    val shortfall = goal.minimumTenths * 100 - earned
    val needTenths = when {
        missing == 0 -> null
        shortfall <= 0 -> 0
        else -> (shortfall + missing - 1) / missing
    }
    return Projection(
        parts = parts,
        extras = scores.filter { score -> Component.entries.none { it.code == codeOf(score) } },
        average = if (graded == 0) null else ((2 * earned + graded) / (2 * graded)) / 10.0,
        need = needTenths?.let { it / 10.0 },
    )
}

/** The goal picked for each unfinished class, by [RegisteredClass.classId]. Kept on this device only. */
class CourseGoals(context: Context) {
    private val prefs = context.getSharedPreferences("grade_goals", Context.MODE_PRIVATE)

    fun get(classId: String): Goal =
        prefs.getString(classId, null)?.let { name -> Goal.entries.firstOrNull { it.name == name } } ?: Goal.APlus

    fun set(classId: String, goal: Goal) = prefs.edit { putString(classId, goal.name) }

    fun clear() = prefs.edit { clear() }
}
