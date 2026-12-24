package app.focustasks.core.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import app.focustasks.R

/** Icons users can pick for projects and habits. [key] is stored: never change one. */
enum class AppIcon(val key: String, @param:DrawableRes val drawable: Int, @param:StringRes val label: Int) {
    INBOX("inbox", R.drawable.ic_inbox, R.string.icon_inbox),
    FOLDER("folder", R.drawable.ic_folder, R.string.icon_folder),
    WORK("work", R.drawable.ic_work, R.string.icon_work),
    SCHOOL("school", R.drawable.ic_school, R.string.icon_school),
    HOME("home", R.drawable.ic_home, R.string.icon_home),
    CODE("code", R.drawable.ic_code, R.string.icon_code),
    BOOK("menu_book", R.drawable.ic_menu_book, R.string.icon_book),
    MIND("psychology", R.drawable.ic_psychology, R.string.icon_mind),
    LANGUAGE("language", R.drawable.ic_language, R.string.icon_language),
    ART("brush", R.drawable.ic_brush, R.string.icon_art),
    MUSIC("music_note", R.drawable.ic_music_note, R.string.icon_music),
    MONEY("savings", R.drawable.ic_savings, R.string.icon_money),
    SHOPPING("shopping_cart", R.drawable.ic_shopping_cart, R.string.icon_shopping),
    TRAVEL("flight", R.drawable.ic_flight, R.string.icon_travel),
    PETS("pets", R.drawable.ic_pets, R.string.icon_pets),
    HEART("favorite", R.drawable.ic_favorite, R.string.icon_heart),
    STAR("star", R.drawable.ic_star, R.string.icon_star),
    FITNESS("fitness_center", R.drawable.ic_fitness_center, R.string.icon_fitness),
    RUN("directions_run", R.drawable.ic_directions_run, R.string.icon_run),
    CALM("self_improvement", R.drawable.ic_self_improvement, R.string.icon_calm),
    SLEEP("bedtime", R.drawable.ic_bedtime, R.string.icon_sleep),
    FOOD("restaurant", R.drawable.ic_restaurant, R.string.icon_food),
    WATER("water_drop", R.drawable.ic_water_drop, R.string.icon_water),
    COFFEE("coffee", R.drawable.ic_coffee, R.string.icon_coffee),
    CLEANING("cleaning_services", R.drawable.ic_cleaning_services, R.string.icon_cleaning),
    MEDICINE("medication", R.drawable.ic_medication, R.string.icon_medicine),
    PLANT("potted_plant", R.drawable.ic_potted_plant, R.string.icon_plant),
    TARGET("target", R.drawable.ic_target, R.string.icon_target),
    ;

    companion object {
        /** Unknown keys (from a newer backup) show a star instead of failing. */
        fun of(key: String): AppIcon = entries.firstOrNull { it.key == key } ?: STAR
    }
}
