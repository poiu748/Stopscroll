package com.stopscroll.app.data

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private const val SCORE_PREFERENCES = "stopscroll_child_scores"

data class ChildDailyScore(val date: String, val points: Int)

fun getChildScore(context: Context, childId: Long): Int =
    context.getSharedPreferences(SCORE_PREFERENCES, Context.MODE_PRIVATE)
        .getInt("score_$childId", 0)

fun getChildDailyScores(context: Context, childId: Long): List<ChildDailyScore> {
    val preferences = context.getSharedPreferences(SCORE_PREFERENCES, Context.MODE_PRIVATE)
    val prefix = "day_${childId}_"
    val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val firstDay = startOfDay(Calendar.getInstance()).apply {
        add(Calendar.DAY_OF_YEAR, -29)
    }
    val firstDayKey = dateFormat.format(firstDay.time)
    val todayKey = dateFormat.format(startOfDay(Calendar.getInstance()).time)

    return preferences.all.mapNotNull { (key, value) ->
        if (!key.startsWith(prefix) || value !is Int) {
            null
        } else {
            val date = key.removePrefix(prefix)
            if (date in firstDayKey..todayKey) ChildDailyScore(date, value) else null
        }
    }.sortedBy { it.date }
}

fun evaluateCompletedDays(
    context: Context,
    childId: Long,
    limitsByPackage: Map<String, Int>
): Int? {
    if (!hasUsageStatsAccess(context)) return null

    val preferences = context.getSharedPreferences(SCORE_PREFERENCES, Context.MODE_PRIVATE)
    val scoreKey = "score_$childId"
    val evaluatedDayKey = "evaluated_day_$childId"
    val dateFormat = SimpleDateFormat("yyyyMMdd", Locale.US).apply { isLenient = false }
    val scoreDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val today = startOfDay(Calendar.getInstance())
    val todayKey = dateFormat.format(today.time)
    val lastEvaluatedKey = preferences.getString(evaluatedDayKey, null)
    if (lastEvaluatedKey == null) {
        preferences.edit().putString(evaluatedDayKey, todayKey).apply()
        return preferences.getInt(scoreKey, 0)
    }

    val lastEvaluated = Calendar.getInstance().apply {
        time = dateFormat.parse(lastEvaluatedKey) ?: return null
    }
    var score = preferences.getInt(scoreKey, 0)
    val completedDays = mutableListOf<ChildDailyScore>()
    lastEvaluated.add(Calendar.DAY_OF_YEAR, 1)

    while (lastEvaluated.before(today)) {
        val nextDay = (lastEvaluated.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1)
        }
        val usage = fetchUsageMillis(
            context,
            lastEvaluated.timeInMillis,
            nextDay.timeInMillis
        )
        val points = if (limitsByPackage.isNotEmpty() && limitsByPackage.all { (packageName, limitMinutes) ->
                (usage[packageName] ?: 0L) <= limitMinutes * 60_000L
            }
        ) 1 else 0
        score += points
        completedDays += ChildDailyScore(scoreDateFormat.format(lastEvaluated.time), points)
        lastEvaluated.add(Calendar.DAY_OF_YEAR, 1)
    }

    preferences.edit().apply {
        putInt(scoreKey, score)
        putString(evaluatedDayKey, dateFormat.format(today.time))
        completedDays.forEach { day ->
            putInt("day_${childId}_${day.date}", day.points)
        }
    }.apply()
    return score
}

private fun startOfDay(calendar: Calendar): Calendar =
    (calendar.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
