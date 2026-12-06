package com.nekolaska.calabiyau.feature.wiki.balance.parser

import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceResult
import com.nekolaska.calabiyau.feature.wiki.balance.model.BalanceSettings
import com.nekolaska.calabiyau.feature.wiki.balance.model.CharacterMeta
import com.nekolaska.calabiyau.feature.wiki.balance.model.CompareSideData
import com.nekolaska.calabiyau.feature.wiki.balance.model.FilterOption
import com.nekolaska.calabiyau.feature.wiki.balance.model.HeroBalanceData
import com.nekolaska.calabiyau.feature.wiki.balance.model.PositionMeta
import data.BalanceResponse
import data.BalanceSeasons
import data.SharedJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object BalanceDataParsers {

    fun buildBalancePayload(
        chartId: String,
        ideToken: String,
        modeCode: String,
        mapCode: String,
        rankCodes: List<String>,
        season1Code: String,
        season2Code: String
    ): String {
        return buildJsonObject {
            put("iChartId", JsonPrimitive(chartId))
            put("iSubChartId", JsonPrimitive(chartId))
            put("sIdeToken", JsonPrimitive(ideToken))
            put("mode", JsonPrimitive(modeCode))
            put("map", JsonPrimitive(mapCode))
            put("rank", buildJsonArray { rankCodes.forEach { add(JsonPrimitive(it)) } })
            put("season1", JsonPrimitive(season1Code))
            put("season2", JsonPrimitive(season2Code))
        }.toString()
    }

    fun parseSettings(body: String): BalanceSettings {
        val json = SharedJson
        val root = json.parseToJsonElement(body).jsonObject
        val code = root["code"]?.jsonPrimitive?.intOrNull ?: error("返回数据格式异常")
        if (code != 0) {
            val msg = root["msg"]?.jsonPrimitive?.contentOrNull ?: "未知错误"
            throw IllegalStateException("SERVER_MSG:$msg")
        }

        val value = root["data"]!!.jsonObject["value"]!!.jsonObject
        val setting = value["setting"]!!.jsonObject
        val roleList = value["role_list"]!!.jsonObject

        fun parseEntry(item: JsonObject): JsonObject = json.parseToJsonElement(item.requiredContent("content")).jsonObject

        fun parseOptions(arr: JsonArray): List<FilterOption> = arr.map { item ->
            val content = parseEntry(item.jsonObject)
            FilterOption(
                code = content.requiredContent("code"),
                name = content.requiredContent("name")
            )
        }

        val modes = parseOptions(setting["mode"]!!.jsonArray)
        check(modes.isNotEmpty() && modes.none { it.code.isBlank() }) { "返回数据格式异常" }
        val maps = parseOptions(setting["map"]!!.jsonArray)
        val ranks = parseOptions(setting["rank"]!!.jsonArray)
        val seasons = BalanceSeasons.merge(
            parseOptions(setting["season"]!!.jsonArray), FilterOption::code, ::FilterOption
        )

        val positions = roleList["position"]!!.jsonArray.map { item ->
            val content = parseEntry(item.jsonObject)
            PositionMeta(
                code = content.requiredContent("position_code"),
                name = content.requiredContent("position_name"),
                imageUrl = content.requiredContent("position_image")
            )
        }

        val characters = roleList["role_list"]!!.jsonArray.map { item ->
            val content = parseEntry(item.jsonObject)
            CharacterMeta(
                code = content.requiredContent("character_code"),
                name = content.requiredContent("character_name"),
                positionCode = content.requiredContent("position_code"),
                campCode = content.requiredContent("camp_code").toIntOrNull() ?: 0,
                imageUrl = content.requiredContent("character_image")
            )
        }

        return BalanceSettings(modes, maps, ranks, seasons, positions, characters)
    }

    fun parseBalanceResult(body: String, compareRequested: Boolean? = null): BalanceResult {
        val response = BalanceResponse.parse(body, compareRequested)
        return BalanceResult(
            attackers = response.attackers.map { it.toHero() },
            defenders = response.defenders.map { it.toHero() },
            compareData = response.comparison?.let { sides ->
                CompareSideData(sides.attackers.mapValues { it.value.toHero() }, sides.defenders.mapValues { it.value.toHero() })
            },
            comparisonMalformed = response.comparisonMalformed
        )
    }

    private fun BalanceResponse.Hero.toHero() = HeroBalanceData(id, name, winRate, selectRate, kd, damageAve, score)

    private fun JsonObject.requiredContent(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull ?: error("返回数据格式异常")
}
