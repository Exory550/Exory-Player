package com.exory550.player.equalizer

import org.json.JSONArray
import org.json.JSONObject

/** A preset the user saved under a name of their own. */
class UserPreset(
    val name: String,
    val levels: IntArray,
    val bass: Int,
    val virtualizer: Int,
    val volume: Int
) {
    companion object {
        fun toJson(presets: List<UserPreset>): String {
            val array = JSONArray()
            presets.forEach {
                array.put(
                    JSONObject()
                        .put("name", it.name)
                        .put("levels", it.levels.joinToString(","))
                        .put("bass", it.bass)
                        .put("virtualizer", it.virtualizer)
                        .put("volume", it.volume)
                )
            }
            return array.toString()
        }

        fun fromJson(json: String): List<UserPreset> {
            return try {
                val array = JSONArray(json)
                (0 until array.length()).map { index ->
                    val item = array.getJSONObject(index)
                    UserPreset(
                        item.getString("name"),
                        item.getString("levels").split(",")
                            .mapNotNull { it.toIntOrNull() }.toIntArray(),
                        item.optInt("bass"),
                        item.optInt("virtualizer"),
                        item.optInt("volume")
                    )
                }
            } catch (e: org.json.JSONException) {
                emptyList()
            }
        }
    }
}
