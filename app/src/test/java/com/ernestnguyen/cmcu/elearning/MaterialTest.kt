package com.ernestnguyen.cmcu.elearning

import com.ernestnguyen.cmcu.elearning.data.EmbedKind
import com.ernestnguyen.cmcu.elearning.data.MaterialBlock
import com.ernestnguyen.cmcu.elearning.data.Span
import com.ernestnguyen.cmcu.elearning.data.embeddedTarget
import com.ernestnguyen.cmcu.elearning.data.net.ElearningJson
import com.ernestnguyen.cmcu.elearning.data.parseMaterial
import com.ernestnguyen.cmcu.elearning.data.staticUrl
import org.junit.Assert.assertEquals
import org.junit.Test

private const val PDF = "https://static.elearning.cmcu.edu.vn/static-lms/static-data/pdf/B373607679D013E6594038D983357D15"

class MaterialTest {
    private fun parse(vararg children: String) =
        parseMaterial(ElearningJson, """{"root":{"type":"root","children":[${children.joinToString(",")}]}}""")

    @Test
    fun slidesEmbeddedThroughGooglesViewerOpenAsThePdfItself() {
        val blocks = parse("""{"type":"iframe","url":"https://docs.google.com/gview?embedded=true&url=$PDF","format":"","version":1}""")
        assertEquals(listOf(MaterialBlock.Embed(PDF, EmbedKind.Pdf)), blocks)
    }

    @Test
    fun theWebsitesOwnPdfNodeAndRelativePathsToo() {
        val blocks = parse("""{"type":"cloud-pdf","sourceUrl":"/static-lms/static-data/pdf/B373607679D013E6594038D983357D15","version":1}""")
        assertEquals(listOf(MaterialBlock.Embed(PDF, EmbedKind.Pdf)), blocks)
        assertEquals(PDF, staticUrl("static-data/pdf/B373607679D013E6594038D983357D15"))
        assertEquals("https://example.com/x", embeddedTarget("https://api.codetabs.com/v1/proxy?quest=https://example.com/x"))
    }

    @Test
    fun textKeepsItsFormattingAndLinks() {
        val blocks = parse(
            """{"type":"paragraph","children":[
                {"type":"text","text":"Nhóm: ","format":1},
                {"type":"link","url":"https://zalo.me/g/abc","children":[{"type":"text","text":"zalo.me/g/abc","format":0}]}
            ]}""",
            """{"type":"heading","tag":"h2","children":[{"type":"text","text":"Chương 1"}]}""",
            // Empty paragraphs, as the editor leaves between others, are dropped.
            """{"type":"paragraph","children":[]}""",
        )
        assertEquals(
            listOf(
                MaterialBlock.Text(listOf(Span("Nhóm: ", bold = true), Span("zalo.me/g/abc", url = "https://zalo.me/g/abc"))),
                MaterialBlock.Text(listOf(Span("Chương 1")), MaterialBlock.Style.Heading),
            ),
            blocks,
        )
    }

    @Test
    fun listsAreNumberedOrBulleted() {
        val blocks = parse(
            """{"type":"list","listType":"number","start":1,"children":[
                {"type":"listitem","children":[{"type":"text","text":"Xem 100% bài giảng"}]},
                {"type":"listitem","children":[{"type":"text","text":"Làm bài tập"}]}
            ]}""",
        )
        assertEquals(listOf("1. Xem 100% bài giảng", "2. Làm bài tập"), blocks.map { (it as MaterialBlock.Text).plain })
    }

    @Test
    fun somethingThatIsntLexicalShowsNothing() {
        assertEquals(emptyList<MaterialBlock>(), parseMaterial(ElearningJson, "static-data/h5p/abc"))
    }
}
