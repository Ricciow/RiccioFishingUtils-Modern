package cloud.glitchdev.rfu.data.other

import cloud.glitchdev.rfu.data.other.data.BooleanEntry
import cloud.glitchdev.rfu.data.other.data.CakesEntry
import cloud.glitchdev.rfu.data.other.data.Entry
import cloud.glitchdev.rfu.data.other.data.FrogcoinBlessingsEntry
import cloud.glitchdev.rfu.data.other.data.InstantEntry
import cloud.glitchdev.rfu.data.other.data.LongEntry
import cloud.glitchdev.rfu.data.other.data.MobyDuckEntry
import cloud.glitchdev.rfu.data.other.data.PartyPresetsEntry
import cloud.glitchdev.rfu.data.other.data.SavedCosmeticStylesEntry
import cloud.glitchdev.rfu.data.other.data.StringEntry
import cloud.glitchdev.rfu.data.other.data.StringSetEntry
import cloud.glitchdev.rfu.utils.JsonFile
import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.JsonSerializationContext
import com.google.gson.JsonSerializer

object OtherManager {
    val file = JsonFile(
        filename = "other.json",
        type = OtherData::class.java,
        defaultFactory = { OtherData() },
        revertOnAlpha = true,
        builder = { builder ->
            builder.registerTypeAdapter(Entry::class.java, object : JsonSerializer<Entry>, JsonDeserializer<Entry> {
                override fun serialize(src: Entry, typeOfSrc: java.lang.reflect.Type, context: JsonSerializationContext): JsonElement {
                    val jsonObject = context.serialize(src, src::class.java).asJsonObject
                    jsonObject.addProperty("type", src::class.simpleName)

                    return jsonObject
                }

                override fun deserialize(json: JsonElement, typeOfT: java.lang.reflect.Type, context: JsonDeserializationContext): Entry {
                    return when (val type = json.asJsonObject["type"].asString) {
                        "StringEntry" -> context.deserialize(json, StringEntry::class.java)
                        "CakesEntry" -> context.deserialize(json, CakesEntry::class.java)
                        "StringSetEntry" -> context.deserialize(json, StringSetEntry::class.java)
                        "BooleanEntry" -> context.deserialize(json, BooleanEntry::class.java)
                        "PartyPresetsEntry" -> context.deserialize(json, PartyPresetsEntry::class.java)
                        "SavedCosmeticStylesEntry" -> context.deserialize(json, SavedCosmeticStylesEntry::class.java)
                        "InstantEntry" -> context.deserialize(json, InstantEntry::class.java)
                        "LongEntry" -> context.deserialize(json, LongEntry::class.java)
                        "MobyDuckEntry" -> context.deserialize(json, MobyDuckEntry::class.java)
                        "FrogcoinBlessingsEntry" -> context.deserialize(json, FrogcoinBlessingsEntry::class.java)
                        else -> throw JsonParseException("Unknown Entry type: $type")
                    }
                }
            })
            builder.create()
        }
    )

    val data
        get() = file.data

    fun getField(key : String) : Entry? {
        return data.savedStuff[key]
    }

    fun getField(key : String, defaultFactory : () -> Entry) : Entry {
        var result = data.savedStuff[key]
        if(result == null) {
            result = defaultFactory()
            setField(key, result)
        }

        return result
    }

    fun setField(key: String, entry: Entry) {
        data.savedStuff[key] = entry
    }
}