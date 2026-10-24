package com.ernestnguyen.cmcu.elearning.data

import com.ernestnguyen.cmcu.elearning.data.net.STATIC_URL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A run of text in one style. */
data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false, val underline: Boolean = false, val url: String? = null)

/** One piece of a course material page. */
sealed interface MaterialBlock {
    data class Text(val spans: List<Span>, val style: Style = Style.Body) : MaterialBlock {
        val plain: String get() = spans.joinToString("") { it.text }
    }

    /** Something the page embeds: lecture slides as a PDF, mostly. */
    data class Embed(val url: String, val kind: EmbedKind) : MaterialBlock

    enum class Style { Heading, Body, Quote }
}

enum class EmbedKind { Pdf, Video, Image, Page }

// Lexical's text format flags.
private const val BOLD = 1
private const val ITALIC = 2
private const val UNDERLINE = 8

/** Nodes that hold a paragraph's worth of inline content. */
private val TEXT_BLOCKS = setOf("paragraph", "heading", "quote", "listitem", "custom-list-item", "collapsible-title")

/**
 * The website's articles are Lexical editor states. This keeps their text, links and lists, and
 * pulls out what they embed (PDFs through Google's viewer or the website's own, videos, images,
 * pages) for the app to open; the editor's fancier nodes keep only the text inside them.
 */
fun parseMaterial(json: Json, content: String): List<MaterialBlock> {
    val root = runCatching { (json.parseToJsonElement(content) as JsonObject)["root"] as? JsonObject }.getOrNull() ?: return emptyList()
    val blocks = mutableListOf<MaterialBlock>()
    MaterialReader(blocks).block(root, listPrefix = null)
    return blocks.filter { it !is MaterialBlock.Text || it.plain.isNotBlank() }
}

private class MaterialReader(private val blocks: MutableList<MaterialBlock>) {
    fun block(node: JsonObject, listPrefix: String?) {
        val type = node.text("type")
        embed(node)?.let {
            blocks += it
            return
        }
        when {
            type == "list" || type == "custom-list" -> list(node)
            type in TEXT_BLOCKS -> {
                val spans = mutableListOf<Span>()
                val embeds = mutableListOf<MaterialBlock>()
                inline(node, spans, embeds, url = null)
                val style = when (type) {
                    "heading" -> MaterialBlock.Style.Heading
                    "quote" -> MaterialBlock.Style.Quote
                    else -> MaterialBlock.Style.Body
                }
                if (spans.any { it.text.isNotBlank() }) {
                    blocks += MaterialBlock.Text(listOfNotNull(listPrefix?.let { Span(it) }) + spans, style)
                }
                blocks += embeds
                // A list inside a list item is its own block, after the item's text.
                children(node).filter { it.text("type") == "list" || it.text("type") == "custom-list" }.forEach(::list)
            }
            else -> children(node).forEach { block(it, listPrefix = null) }
        }
    }

    private fun list(node: JsonObject) {
        val numbered = node.text("listType") == "number"
        var number = (node["start"] as? JsonPrimitive)?.intOrNull ?: 1
        for (item in children(node)) {
            block(item, listPrefix = if (numbered) "${number++}. " else "• ")
        }
    }

    private fun inline(node: JsonObject, spans: MutableList<Span>, embeds: MutableList<MaterialBlock>, url: String?) {
        for (child in children(node)) {
            val type = child.text("type")
            embed(child)?.let {
                embeds += it
                continue
            }
            when (type) {
                "linebreak" -> spans += Span("\n")
                "tab" -> spans += Span("\t")
                "list", "custom-list" -> Unit
                "link", "autolink" -> inline(child, spans, embeds, child.text("url") ?: url)
                else -> {
                    val text = child.text("text")
                    if (text != null) {
                        val format = (child["format"] as? JsonPrimitive)?.intOrNull ?: 0
                        spans += Span(text, bold = format and BOLD != 0, italic = format and ITALIC != 0, underline = format and UNDERLINE != 0, url = url)
                    } else {
                        inline(child, spans, embeds, url)
                    }
                }
            }
        }
    }

    private fun embed(node: JsonObject): MaterialBlock.Embed? {
        val type = node.text("type")
        val (url, kind) = when (type) {
            "cloud-pdf" -> node.text("sourceUrl") to EmbedKind.Pdf
            "cloud-video" -> node.text("videoUrl") to EmbedKind.Video
            "youtube" -> node.text("videoID")?.let { "https://www.youtube.com/watch?v=$it" } to EmbedKind.Video
            "image", "inline-image" -> node.text("src") to EmbedKind.Image
            "iframe" -> node.text("url")?.let { url ->
                val target = embeddedTarget(url)
                // The website shows any embed with "pdf" in its address as a PDF.
                target to if ("pdf" in target.lowercase()) EmbedKind.Pdf else EmbedKind.Page
            } ?: (null to EmbedKind.Page)
            else -> return null
        }
        return url?.takeIf(String::isNotBlank)?.let { MaterialBlock.Embed(staticUrl(it), kind) }
    }

    private fun children(node: JsonObject): List<JsonObject> = (node["children"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
}

private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

/** What a viewer embed shows: the file Google's viewer or a CORS proxy was handed, else the embed itself. */
internal fun embeddedTarget(url: String): String {
    val parsed = url.toHttpUrlOrNull() ?: return url
    val viewer = parsed.host == "docs.google.com" && (parsed.encodedPath == "/gview" || parsed.encodedPath.endsWith("/viewer"))
    val proxy = parsed.host == "api.codetabs.com"
    return when {
        viewer -> parsed.queryParameter("url")
        proxy -> parsed.queryParameter("quest")
        else -> null
    } ?: url
}

/** The website stores its own files as paths under the static host, sometimes with the leading segment and sometimes without. */
internal fun staticUrl(path: String): String {
    if (path.startsWith("http://") || path.startsWith("https://")) return path
    val segment = STATIC_URL.substringAfterLast('/')
    val relative = path.removePrefix("/").removePrefix("$segment/").removePrefix("/")
    return "$STATIC_URL/$relative"
}
