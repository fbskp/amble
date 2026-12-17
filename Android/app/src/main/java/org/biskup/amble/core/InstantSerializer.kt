package org.biskup.amble.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant
import java.time.format.DateTimeFormatter

/**
 * Dates are written as ISO 8601 in UTC with milliseconds ("2026-12-15T10:30:00.123Z"), the same text the iOS app
 * writes in its export file. Reading accepts any ISO 8601 instant, with or without fractions.
 */
object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    private val out = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(java.time.ZoneOffset.UTC)

    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(out.format(value))
    override fun deserialize(decoder: Decoder): Instant = parse(decoder.decodeString())

    fun format(t: Instant): String = out.format(t)

    fun parse(text: String): Instant = try {
        Instant.parse(text)
    } catch (e: java.time.format.DateTimeParseException) {
        java.time.OffsetDateTime.parse(text).toInstant()   // "+01:00" style offsets
    }
}
