package app.focustasks.feature.habits

import java.time.LocalDate

object HabitTags {
    const val LIST = "habit_list"
    const val ADD = "habit_add"
    const val REORDER = "habit_reorder"
    const val PROGRESS = "habit_progress"
    const val DETAIL = "habit_detail"
    const val EDIT = "habit_edit"
    const val ARCHIVE = "habit_archive"
    const val DELETE = "habit_delete"
    const val START_FOCUS = "habit_start_focus"
    const val TOGGLE_TODAY = "habit_toggle_today"
    const val MINUS = "habit_minus"
    const val PLUS = "habit_plus"
    const val TODAY_COUNT = "habit_today_count"
    const val STREAK = "habit_streak"
    const val BEST = "habit_best"
    const val TOTAL = "habit_total"
    const val EDITOR = "habit_editor"
    const val NAME = "habit_name"
    const val SAVE = "habit_save"
    const val ADD_REMINDER = "habit_add_reminder"
    const val PREVIOUS_MONTH = "habit_previous_month"
    fun card(name: String) = "habit_card_$name"
    fun check(name: String) = "habit_check_$name"
    fun up(name: String) = "habit_up_$name"
    fun restore(name: String) = "habit_restore_$name"
    fun task(title: String) = "habit_task_$title"
    fun day(date: LocalDate) = "habit_day_$date"
}
