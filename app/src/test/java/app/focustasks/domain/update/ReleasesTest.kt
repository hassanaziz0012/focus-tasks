package app.focustasks.domain.update

import app.focustasks.testing.releaseJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleasesTest {
    private fun v(text: String) = SemVer.parse(text)!!

    @Test
    fun versionsCompareByNumber() {
        assertTrue(v("0.10.0") > v("0.9.9"))
        assertTrue(v("1.0.0") > v("0.99.99"))
        assertTrue(v("v1.2.3") > v("1.2.2-debug"))
        assertEquals(v("1.2.3-debug"), v("v1.2.3"))
        assertNull(SemVer.parse("1.2"))
        assertNull(SemVer.parse("latest"))
    }

    @Test
    fun releaseNeedsBothAssets() {
        val parsed = parseRelease(releaseJson("1.2.0", "https://x", 10)) as ParsedRelease.Ok
        assertEquals("1.2.0", parsed.release.version)
        assertEquals("https://x/download/focus-tasks-1.2.0.apk", parsed.release.apkUrl)
        assertEquals("https://x/download/focus-tasks-1.2.0.apk.sha256", parsed.release.checksumUrl)
        assertEquals(10, parsed.release.apkSize)
        assertEquals(ParsedRelease.NoApk, parseRelease("""{"tag_name":"v1.0.0","assets":[]}"""))
    }

    @Test
    fun draftsAndPrereleasesAreIgnored() {
        assertEquals(ParsedRelease.Ignored, parseRelease(releaseJson("1.0.0", "https://x", 1, extra = "\"draft\":true,")))
        assertEquals(ParsedRelease.Ignored, parseRelease(releaseJson("1.0.0", "https://x", 1, extra = "\"prerelease\":true,")))
    }

    @Test
    fun nonsenseIsMalformed() {
        listOf("", "<html>", "[]", "{}", """{"tag_name":"nightly"}""", """{"tag_name":3,"assets":1}""")
            .forEach { assertEquals(it, ParsedRelease.Malformed, parseRelease(it)) }
    }

    @Test
    fun checksumMustBeForTheFile() {
        val hash = "ab".repeat(32)
        assertEquals(hash, parseChecksum("$hash  a.apk\n", "a.apk"))
        assertEquals(hash, parseChecksum("${hash.uppercase()} *a.apk", "a.apk"))
        assertEquals(hash, parseChecksum(hash, "a.apk"))
        assertNull(parseChecksum("$hash  b.apk", "a.apk"))
        assertNull(parseChecksum("abc  a.apk", "a.apk"))
        assertNull(parseChecksum("", "a.apk"))
    }

    @Test
    fun markdownBecomesBlocks() {
        val blocks = parseMarkdown("### Added\n\n- One **bold** `code`\n  wrapped\n  - nested [link](https://x)\n\nA *plain*\nparagraph <!-- no -->")
        assertEquals(
            listOf(
                Block.Heading(listOf(Span("Added"))),
                Block.Bullet(listOf(Span("One "), Span("bold", bold = true), Span(" "), Span("code", code = true), Span(" wrapped")), 0),
                Block.Bullet(listOf(Span("nested "), Span("link")), 1),
                Block.Paragraph(listOf(Span("A "), Span("plain", italic = true), Span(" paragraph"))),
            ),
            blocks,
        )
    }
}
