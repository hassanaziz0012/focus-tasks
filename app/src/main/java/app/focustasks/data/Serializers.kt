package app.focustasks.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

object LocalDateTimeSerializer : KSerializer<LocalDateTime> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("LocalDateTime", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDateTime) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDateTime = LocalDateTime.parse(decoder.decodeString())
}

/** A set of weekdays packed in an Int, Monday = bit 0. */
@JvmInline
@kotlinx.serialization.Serializable
value class Weekdays(val mask: Int) {
    operator fun contains(day: DayOfWeek): Boolean = mask and (1 shl (day.value - 1)) != 0
    fun with(day: DayOfWeek, included: Boolean = true): Weekdays {
        val bit = 1 shl (day.value - 1)
        return Weekdays(if (included) mask or bit else mask and bit.inv())
    }
    val days: List<DayOfWeek> get() = DayOfWeek.entries.filter { it in this }
    val isEmpty: Boolean get() = mask and ALL_MASK == 0

    companion object {
        private const val ALL_MASK = 0b1111111
        val None = Weekdays(0)
        val All = Weekdays(ALL_MASK)
        val Workdays = Weekdays(0b0011111)
        fun of(vararg days: DayOfWeek): Weekdays = days.fold(None) { acc, day -> acc.with(day) }
    }
}
