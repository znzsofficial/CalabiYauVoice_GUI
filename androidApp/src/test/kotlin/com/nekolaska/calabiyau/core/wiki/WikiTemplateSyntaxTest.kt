package com.nekolaska.calabiyau.core.wiki

import kotlin.test.Test
import kotlin.test.assertEquals

class WikiTemplateSyntaxTest {
    @Test fun exactNamesAndTopLevelSeparatorsIgnoreNestedMarkup() {
        val source = """
            <!-- {{卡片|错误=旧内容}} -->
            {{卡片 /说明|错误=别的模板}}
            {{ 卡片
            |[[页面|不是=参数]]
            |说明=[[文件:预览图.png|link=目标|标题={{格式|色=蓝|值=字}}]]
            |值={{{默认|甲=乙}}}
            |网址=[https://example.test/?a=b|c 说明]
            |备注=前<!-- |错误=不可见 -->后
            |说明=后置值
            }}
            <!-- {{卡片|错误=未公开}}
        """.trimIndent()
        val template = source.wikiTemplates("卡片").single()
        assertEquals("{{ 卡片", source.substring(template.range).lineSequence().first())
        assertEquals(listOf(
            "说明" to "[[文件:预览图.png|link=目标|标题={{格式|色=蓝|值=字}}]]",
            "值" to "{{{默认|甲=乙}}}", "网址" to "[https://example.test/?a=b|c 说明]",
            "备注" to "前后", "说明" to "后置值"
        ), template.arguments.wikiNamedArguments())
        assertEquals("后置值", template.namedParameters()["说明"])
    }

    @Test fun literalExamplesDoNotHideTheRealTemplateOrSplitArguments() {
        val source = "<nowiki><!-- {{卡片|示例}}</nowiki>{{卡片|标签=<nowiki><!-- | = }}</nowiki> 后文|下项=值}}"
        val template = source.wikiTemplates("卡片").single()
        assertEquals(mapOf("标签" to "<nowiki><!-- | = }}</nowiki> 后文", "下项" to "值"), template.namedParameters())
        assertEquals(listOf("前", "[[A|B]]", "甲|尾"), "前|[[A|B]]|甲|尾".splitWikiTopLevel('|', limit = 3))
    }

    @Test fun unterminatedExternalLinkDoesNotConsumeItsTemplateOrFollowingText() {
        val broken = "{{卡片|网址=[https://example.test/?a=b|值=留下}}"
        val source = "$broken 外面的方括号]{{后续|名称=测试}}"
        val templates = source.wikiTemplates()

        assertEquals(listOf("卡片", "后续"), templates.map { it.name })
        assertEquals(broken, source.substring(templates.first().range))
        assertEquals(mapOf("网址" to "[https://example.test/?a=b", "值" to "留下"), templates.first().namedParameters())
        assertEquals("卡片 外面的方括号]后续", source.replaceWikiTemplates { it.name })
    }

    @Test fun replacingOuterTemplatesKeepsAdjacentTemplatesAndDropsAnUnfinishedTail() {
        val source = "前{{外层|{{内层}}}}{{并列}}后{{未闭合|{{尾部内层}}"

        assertEquals("前[外层][并列]后", source.replaceWikiTemplates { "[${it.name}]" })
    }

    @Test fun externalLinkKeepsNestedTemplateAndParameterArgumentsTogether() {
        val link = "[https://example.test/?a=b|c [[页面|{{标签|文字={{{文字|默认=值}}}}}]] 尾部|说明]"
        val source = "{{卡片|网址=$link|值=留下}}"
        val templates = source.wikiTemplates()

        assertEquals(listOf("卡片", "标签"), templates.map { it.name })
        assertEquals(mapOf("网址" to link, "值" to "留下"), templates.first().namedParameters())
        assertEquals(mapOf("文字" to "{{{文字|默认=值}}}"), templates.last().namedParameters())
    }

    @Test fun unterminatedExternalLinkInsideParameterDoesNotConsumeTheTemplate() {
        val source = "{{卡片|网址={{{网址|[//example.test 默认}}}|值=留下}}"
        val template = source.wikiTemplates().single()
        assertEquals(mapOf("网址" to "{{{网址|[//example.test 默认}}}", "值" to "留下"), template.namedParameters())
    }

    @Test fun recoveryDoesNotCloseIncompleteTemplatesOrUnterminatedInternalLinks() {
        assertEquals(emptyList(), "{{卡片|网址=[https://example.test".wikiTemplates())
        assertEquals(emptyList(), "{{卡片|链接=[[页面}}".wikiTemplates())
    }
}
