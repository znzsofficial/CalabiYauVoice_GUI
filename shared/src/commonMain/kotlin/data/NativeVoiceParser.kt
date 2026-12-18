package data

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler

private const val MAX_TREE_CHARS = 1024 * 1024
private const val MAX_XML_DEPTH = 128
private val audioPrefix = Regex("^(?:文件|File)[:：]", RegexOption.IGNORE_CASE)
private val subtitleBreak = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)

/** The MediaWiki tree has direct level-2 headings and positional `语音台词` template parameters. */
internal suspend fun parseNativeVoiceTree(tree: String): List<NativeVoiceSection> {
    // Reject DTD syntax before handing off to either platform's SAX implementation.
    if (tree.length > MAX_TREE_CHARS || tree.isBlank() || "<!DOCTYPE" in tree) {
        throw WikiQueryFailure("语音页的 XML 无效", issue = WikiLookupIssue.Reason.VOICE_INVALID)
    }
    val context = currentCoroutineContext()
    context.ensureActive()
    val handler = VoiceTreeHandler(context)
    val factory = SAXParserFactory.newInstance().apply {
        // Android's Expat reader enables namespaces unless the factory sets this explicitly.
        isNamespaceAware = false
    }
    val parser = factory.newSAXParser().xmlReader.apply {
        contentHandler = handler
        errorHandler = handler
        entityResolver = handler
    }
    try {
        StringReader(tree.removePrefix("\uFEFF")).use { parser.parse(InputSource(it)) }
    } catch (error: SAXException) {
        context.ensureActive()
        throw WikiQueryFailure("语音页的 XML 无效", error, issue = WikiLookupIssue.Reason.VOICE_INVALID)
    }
    context.ensureActive()
    return handler.sections.toList()
}

private class VoiceTreeHandler(private val context: CoroutineContext) : DefaultHandler() {
    val sections = mutableListOf<NativeVoiceSection>()
    private var sectionTitle = ""
    private var lines = mutableListOf<NativeVoiceLine>()
    private var template: VoiceTemplate? = null
    private var part: VoicePart? = null
    private var depth = 0
    private var textDepth = 0
    private val text = StringBuilder()

    override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
        context.ensureActive()
        depth++
        if (depth > MAX_XML_DEPTH) throw SAXException("语音页的 XML 层级过深")
        val name = qName.ifEmpty { localName.orEmpty() }
        when (depth) {
            1 -> if (name != "root") throw SAXException("语音页缺少 MediaWiki 根节点")
            2 -> when {
                name == "h" && attributes.unqualifiedValue("level") == "2" -> startText()
                name == "template" -> template = VoiceTemplate()
            }
            3 -> if (template != null) when (name) {
                "title" -> startText()
                "part" -> part = VoicePart()
            }
            4 -> part?.let { item ->
                when (name) {
                    "name" -> {
                        item.index = attributes.unqualifiedValue("index")
                        startText()
                    }
                    "value" -> startText()
                    else -> Unit
                }
            }
        }
    }

    override fun characters(ch: CharArray, start: Int, length: Int) {
        if (textDepth != 0) text.append(ch, start, length)
    }

    override fun endElement(uri: String?, localName: String?, qName: String) {
        context.ensureActive()
        if (depth == textDepth) {
            val value = text.toString()
            textDepth = 0
            when (depth) {
                2 -> {
                    finishSection()
                    sectionTitle = headingTitle(value)
                }
                3 -> template?.title = value.trim()
                4 -> if (qName.ifEmpty { localName.orEmpty() } == "name") part?.name = value.trim() else part?.value = value.trim()
            }
        }
        when (depth) {
            1 -> finishSection()
            2 -> {
                template?.let { lines.addAll(it.voiceLines(context)) }
                template = null
            }
            3 -> {
                part?.let { template?.add(it) }
                part = null
            }
        }
        depth--
    }

    private fun startText() {
        textDepth = depth
        text.setLength(0)
    }

    private fun finishSection() {
        if (sectionTitle.isNotEmpty() || lines.isNotEmpty()) sections += NativeVoiceSection(sectionTitle, lines.toList())
        lines = mutableListOf()
    }

    override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
        throw SAXException("语音页不支持外部 XML 实体")

    override fun error(e: SAXParseException): Unit = throw e
    override fun fatalError(e: SAXParseException): Unit = throw e
}

private class VoicePart(var index: String? = null, var name: String = "", var value: String = "")

private fun Attributes.unqualifiedValue(name: String): String? = getValue(name) ?: getValue("", name)

private class VoiceTemplate {
    var title = ""
    private val positional = mutableMapOf<Int, String>()
    private var japanese = false
    private var english = false

    fun add(part: VoicePart) {
        val index = part.index
        if (index != null) {
            val position = index.toIntOrNull() ?: return
            if (position in 1..MAX_TREE_CHARS) positional[position] = part.value
        } else when (part.name) {
            "ja" -> japanese = part.value == "1"
            "en" -> english = part.value == "1"
        }
    }

    fun voiceLines(context: CoroutineContext): List<NativeVoiceLine> {
        if (title != "语音台词") return emptyList()
        val stride = when {
            english -> 7
            japanese -> 5
            else -> 3
        }
        // Sparse arguments keep their slots; a large index cannot allocate empty rows.
        val starts = positional.keys.mapTo(sortedSetOf()) { (it - 1) / stride * stride + 1 }
        return buildList {
            for (start in starts) {
                context.ensureActive()
                val line = NativeVoiceLine(
                    category = positional[start].orEmpty(),
                    cnAudio = cleanAudio(positional[start + 1].orEmpty()),
                    cnText = cleanSubtitle(positional[start + 2].orEmpty()),
                    jpAudio = if (stride >= 5) cleanAudio(positional[start + 3].orEmpty()) else "",
                    jpText = if (stride >= 5) cleanSubtitle(positional[start + 4].orEmpty()) else "",
                    enAudio = if (english) cleanAudio(positional[start + 5].orEmpty()) else "",
                    enText = if (english) cleanSubtitle(positional[start + 6].orEmpty()) else ""
                )
                if (line.hasVoiceContent()) add(line)
            }
        }
    }
}

private fun headingTitle(raw: String): String =
    if (raw.length > 4 && raw.startsWith("==") && raw.endsWith("==")) {
        raw.substring(2, raw.length - 2).trim()
    } else ""

private fun cleanAudio(raw: String): String = audioPrefix.replaceFirst(raw, "").trim()

private fun cleanSubtitle(raw: String): String = raw.replace("<u>", "").replace("</u>", "")
    .replace(subtitleBreak, "").replace("&nbsp;", " ")
    .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").trim()
