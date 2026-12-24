package app.focustasks.feature.sound

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import app.focustasks.R
import app.focustasks.data.settings.SoundSettings
import app.focustasks.domain.timer.TimerPhase

/** White noise loops. [key] is stored in settings; [seconds] is the exact loop length, to trim decoder padding. */
enum class Noise(
    val key: String,
    @param:RawRes val res: Int,
    val seconds: Int,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
) {
    TICK_TOCK("tick_tock", R.raw.noise_tick_tock, 30, R.string.noise_tick_tock, R.drawable.ic_schedule),
    COUNTDOWN("countdown", R.raw.noise_countdown, 30, R.string.noise_countdown, R.drawable.ic_hourglass_top),
    RAIN("rain", R.raw.noise_rain, 45, R.string.noise_rain, R.drawable.ic_rainy),
    STREAM("stream", R.raw.noise_stream, 40, R.string.noise_stream, R.drawable.ic_water),
    OCEAN("ocean", R.raw.noise_ocean, 45, R.string.noise_ocean, R.drawable.ic_waves),
    WIND("wind", R.raw.noise_wind, 45, R.string.noise_wind, R.drawable.ic_air),
    CRICKETS("crickets", R.raw.noise_crickets, 40, R.string.noise_crickets, R.drawable.ic_bug_report),
    BONFIRE("bonfire", R.raw.noise_bonfire, 40, R.string.noise_bonfire, R.drawable.ic_local_fire_department),
    CAFE("cafe", R.raw.noise_cafe, 45, R.string.noise_cafe, R.drawable.ic_coffee),
    LIBRARY("library", R.raw.noise_library, 50, R.string.noise_library, R.drawable.ic_menu_book),
    CLASSROOM("classroom", R.raw.noise_classroom, 45, R.string.noise_classroom, R.drawable.ic_school),
    FOREST("forest", R.raw.noise_forest, 50, R.string.noise_forest, R.drawable.ic_forest),
    WHITE("white", R.raw.noise_white, 30, R.string.noise_white, R.drawable.ic_graphic_eq),
    PINK("pink", R.raw.noise_pink, 30, R.string.noise_pink, R.drawable.ic_graphic_eq),
    BROWN("brown", R.raw.noise_brown, 30, R.string.noise_brown, R.drawable.ic_graphic_eq),
    ;

    companion object {
        fun of(key: String?): Noise? = entries.firstOrNull { it.key == key }
    }
}

enum class Alarm(val key: String, @param:RawRes val res: Int, @param:StringRes val label: Int) {
    CHIMES("chimes", R.raw.alarm_chimes, R.string.alarm_chimes),
    MARIMBA("marimba", R.raw.alarm_marimba, R.string.alarm_marimba),
    TEMPLE_BELL("temple_bell", R.raw.alarm_temple_bell, R.string.alarm_temple_bell),
    BRIGHT_BELLS("bright_bells", R.raw.alarm_bright_bells, R.string.alarm_bright_bells),
    SINGING_BOWL("singing_bowl", R.raw.alarm_singing_bowl, R.string.alarm_singing_bowl),
    KALIMBA("kalimba", R.raw.alarm_kalimba, R.string.alarm_kalimba),
    MUSIC_BOX("music_box", R.raw.alarm_music_box, R.string.alarm_music_box),
    HARP("harp", R.raw.alarm_harp, R.string.alarm_harp),
    SUNRISE("sunrise", R.raw.alarm_sunrise, R.string.alarm_sunrise),
    SOFT_DIGITAL("soft_digital", R.raw.alarm_soft_digital, R.string.alarm_soft_digital),
    ;

    companion object {
        /** What a stored key plays after [phase]; null is silent. Unknown keys and "default" use the phase's default. */
        fun resolve(key: String, phase: TimerPhase): Alarm? = when (key) {
            SoundSettings.SILENT -> null
            else -> entries.firstOrNull { it.key == key } ?: if (phase == TimerPhase.FOCUS) CHIMES else MARIMBA
        }
    }
}

/** Short interface sounds. */
enum class SoundCue(@param:RawRes val res: Int) {
    START(R.raw.cue_start),
    WARNING(R.raw.cue_tick_warning),
    COIN(R.raw.cue_coin),
    GROW(R.raw.cue_grow),
}
