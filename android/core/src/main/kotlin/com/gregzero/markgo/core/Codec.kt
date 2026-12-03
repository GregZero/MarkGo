package com.gregzero.markgo.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Un objet lu dans le dossier, avec le JSON d'origine.
 * Le JSON d'origine sert à conserver les champs inconnus à la réécriture (DATA_FORMAT.md § 3).
 */
data class Stored<T : Entity>(val value: T, val raw: JsonObject? = null, val path: String? = null)

object Codec {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = false
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    fun parseObject(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

    fun <T> decode(serializer: KSerializer<T>, obj: JsonObject): T = json.decodeFromJsonElement(serializer, obj)

    /** Encode [value] en conservant les champs de [original] que le modèle ne connaît pas, à tous les niveaux. */
    fun <T> encode(serializer: KSerializer<T>, value: T, original: JsonObject?): String {
        val encoded = json.encodeToJsonElement(serializer, value)
        val merged = if (original != null && encoded is JsonObject) {
            mergeUnknown(original, encoded, serializer.descriptor)
        } else {
            encoded
        }
        return json.encodeToString(JsonElement.serializer(), merged) + "\n"
    }

    private fun mergeUnknown(original: JsonObject, encoded: JsonObject, descriptor: SerialDescriptor): JsonObject {
        val known = (0 until descriptor.elementsCount).associateBy { descriptor.getElementName(it) }
        val result = LinkedHashMap<String, JsonElement>()
        // Ordre : celui du modèle, puis les champs inconnus dans leur ordre d'origine.
        for ((key, value) in encoded) {
            val before = original[key]
            val index = known[key]
            result[key] = if (before is JsonObject && value is JsonObject && index != null) {
                mergeUnknown(before, value, descriptor.getElementDescriptor(index))
            } else {
                value
            }
        }
        for ((key, value) in original) {
            if (key !in known && key !in result) result[key] = value
        }
        return JsonObject(result)
    }
}
