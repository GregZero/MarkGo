package com.gregzero.markgo.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Horodatages ISO 8601 UTC avec millisecondes (`2026-12-03T14:02:01.123Z`), voir DATA_FORMAT.md § 3. */
object Timestamps {
    private val format: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    fun format(instant: Instant): String = format.format(instant)

    /** Accepte aussi l'absence de millisecondes. */
    fun parse(text: String): Instant = Instant.parse(text)

    /** Instant courant tronqué à la milliseconde, pour que l'écriture puis la relecture donnent la même valeur. */
    fun now(): Instant = Instant.now().truncatedTo(ChronoUnit.MILLIS)
}

object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("markgo.Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(Timestamps.format(value))
    override fun deserialize(decoder: Decoder): Instant = Timestamps.parse(decoder.decodeString())
}
