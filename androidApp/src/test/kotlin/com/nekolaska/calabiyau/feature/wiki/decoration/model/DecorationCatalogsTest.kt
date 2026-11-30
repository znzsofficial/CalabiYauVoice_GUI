package com.nekolaska.calabiyau.feature.wiki.decoration.model

import kotlin.test.Test
import kotlin.test.assertEquals

class DecorationCatalogsTest {
    @Test
    fun tenVerifiedDirectoriesUsePairedLuaAndComplexDirectoriesStayHtml() {
        val policies = DecorationCatalogs.policies
        assertEquals(15, policies.map { it.pageName }.distinct().size)
        val lua = policies.filter { it.source is DecorationCatalogSource.Lua }
        assertEquals(setOf("封装", "聊天气泡", "聊天气泡移动端", "头套", "超弦体动作", "房间外观", "头像框", "极限推进模式载具外观", "休息室手办", "个性名片"), lua.map { it.pageName }.toSet())
        assertEquals(listOf(52,37,70,9,16,7,71,15,14,5), lua.map { (it.source as DecorationCatalogSource.Lua).minimumItems })
        assertEquals(setOf("基板", "喷漆", "勋章", "勋章移动端", "登场特效"), policies.filter { it.source == DecorationCatalogSource.Html }.map { it.pageName }.toSet())
        assertEquals("模块:获得方式/HeadFrameMobile", (DecorationCatalogs.forPage("头像框").source as DecorationCatalogSource.Lua).waysPage)
        val mobileChat = DecorationCatalogs.forPage("聊天气泡移动端").source as DecorationCatalogSource.Lua
        assertEquals("模块:玩家装饰移动端/ChatBubblesData", mobileChat.modulePage)
        assertEquals("模块:获得方式/ChatBubblesMobile", mobileChat.waysPage)
        assertEquals("移动端", mobileChat.platform)
        assertEquals(DecorationCatalogSource.Html, DecorationCatalogs.forPage("未登记").source)
    }
}
