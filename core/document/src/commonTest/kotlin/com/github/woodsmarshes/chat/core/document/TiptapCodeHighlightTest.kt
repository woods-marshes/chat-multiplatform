package com.github.woodsmarshes.chat.core.document

import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenKind.ANNOTATION
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenKind.COMMENT
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenKind.KEYWORD
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenKind.NUMBER
import com.github.woodsmarshes.chat.core.document.TiptapCodeTokenKind.STRING
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TiptapCodeHighlightTest {
    @Test
    fun tokenizesKotlinWithExactOffsets() {
        val code =
            "@Composable\n" +
                "fun answer(): Int {\n" +
                "    // note\n" +
                "    val text = \"hi\"\n" +
                "    return 42\n" +
                "}"

        assertEquals(
            listOf(
                TiptapCodeToken(0, 11, ANNOTATION),
                TiptapCodeToken(12, 15, KEYWORD),
                TiptapCodeToken(36, 43, COMMENT),
                TiptapCodeToken(48, 51, KEYWORD),
                TiptapCodeToken(59, 63, STRING),
                TiptapCodeToken(68, 74, KEYWORD),
                TiptapCodeToken(75, 77, NUMBER),
            ),
            TiptapCodeHighlighter.tokenize(code, "kotlin"),
        )
    }

    @Test
    fun tokenizesJavaScriptAndTypeScript() {
        val js = "const name = \"chat\"; // js"
        assertEquals(
            listOf(
                KEYWORD to "const",
                STRING to "\"chat\"",
                COMMENT to "// js",
            ),
            summarize(js, TiptapCodeHighlighter.tokenize(js, "js")),
        )

        val ts = "interface User { readonly id: number }"
        assertEquals(
            listOf(
                KEYWORD to "interface",
                KEYWORD to "readonly",
                KEYWORD to "number",
            ),
            summarize(ts, TiptapCodeHighlighter.tokenize(ts, "ts")),
        )
    }

    @Test
    fun tokenizesPython() {
        val code = "@cache\ndef greet(name):\n    # hi\n    return f\"hi {name}\""
        assertEquals(
            listOf(
                ANNOTATION to "@cache",
                KEYWORD to "def",
                COMMENT to "# hi",
                KEYWORD to "return",
                STRING to "f\"hi {name}\"",
            ),
            summarize(code, TiptapCodeHighlighter.tokenize(code, "python")),
        )

        val triple = "text = \"\"\"line1\nline2\"\"\""
        assertEquals(
            listOf(STRING to "\"\"\"line1\nline2\"\"\""),
            summarize(triple, TiptapCodeHighlighter.tokenize(triple, "py")),
        )
    }

    @Test
    fun tokenizesJson() {
        val code = "{\"ok\": true, \"n\": 1.5, \"s\": \"x\"}"
        assertEquals(
            listOf(
                STRING to "\"ok\"",
                KEYWORD to "true",
                STRING to "\"n\"",
                NUMBER to "1.5",
                STRING to "\"s\"",
                STRING to "\"x\"",
            ),
            summarize(code, TiptapCodeHighlighter.tokenize(code, "json")),
        )
    }

    @Test
    fun tokenizesSqlCaseInsensitively() {
        val code = "SeLeCt 'it''s' FROM t WHERE n = 2.5 -- note"
        assertEquals(
            listOf(
                KEYWORD to "SeLeCt",
                STRING to "'it''s'",
                KEYWORD to "FROM",
                KEYWORD to "WHERE",
                NUMBER to "2.5",
                COMMENT to "-- note",
            ),
            summarize(code, TiptapCodeHighlighter.tokenize(code, "sql")),
        )
    }

    @Test
    fun tokenizesShell() {
        val code = "#!/bin/bash\nif [ \"\$x\" = 1 ]; then echo 'hi' # note\nfi"
        assertEquals(
            listOf(
                COMMENT to "#!/bin/bash",
                KEYWORD to "if",
                STRING to "\"\$x\"",
                NUMBER to "1",
                KEYWORD to "then",
                STRING to "'hi'",
                COMMENT to "# note",
                KEYWORD to "fi",
            ),
            summarize(code, TiptapCodeHighlighter.tokenize(code, "sh")),
        )
    }

    @Test
    fun tokenizesYaml() {
        val code = "name: \"demo\"\nenabled: true\ncount: 42 # note"
        assertEquals(
            listOf(
                STRING to "\"demo\"",
                KEYWORD to "true",
                NUMBER to "42",
                COMMENT to "# note",
            ),
            summarize(code, TiptapCodeHighlighter.tokenize(code, "yaml")),
        )
    }

    @Test
    fun supportsAllListedLanguagesAndAliases() {
        val samples =
            listOf(
                LanguageSample(
                    listOf("kotlin", "kt"),
                    "fun f() = 1",
                    listOf(KEYWORD to "fun", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("java"),
                    "public class A { int x = 1; }",
                    listOf(KEYWORD to "public", KEYWORD to "class", KEYWORD to "int", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("javascript", "js", "jsx"),
                    "const x = \"a\"",
                    listOf(KEYWORD to "const", STRING to "\"a\""),
                ),
                LanguageSample(
                    listOf("typescript", "ts", "tsx"),
                    "const x: number = 1",
                    listOf(KEYWORD to "const", KEYWORD to "number", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("python", "py"),
                    "def f(): return 1",
                    listOf(KEYWORD to "def", KEYWORD to "return", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("json"),
                    "{\"a\": true}",
                    listOf(STRING to "\"a\"", KEYWORD to "true"),
                ),
                LanguageSample(
                    listOf("sql"),
                    "SELECT 1",
                    listOf(KEYWORD to "SELECT", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("shell", "sh", "bash", "zsh"),
                    "if [ 1 ]; then echo 1; fi",
                    listOf(
                        KEYWORD to "if",
                        NUMBER to "1",
                        KEYWORD to "then",
                        NUMBER to "1",
                        KEYWORD to "fi",
                    ),
                ),
                LanguageSample(
                    listOf("c"),
                    "int main() { return 0; }",
                    listOf(KEYWORD to "int", KEYWORD to "return", NUMBER to "0"),
                ),
                LanguageSample(
                    listOf("cpp", "c++", "cc", "cxx", "hpp"),
                    "class A { public: int x; };",
                    listOf(KEYWORD to "class", KEYWORD to "public", KEYWORD to "int"),
                ),
                LanguageSample(
                    listOf("csharp", "cs"),
                    "using System; class A { int x = 1; }",
                    listOf(KEYWORD to "using", KEYWORD to "class", KEYWORD to "int", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("go"),
                    "func main() { return 1 }",
                    listOf(KEYWORD to "func", KEYWORD to "return", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("rust"),
                    "fn main() { let x = 1; }",
                    listOf(KEYWORD to "fn", KEYWORD to "let", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("swift"),
                    "let x: Int = 1",
                    listOf(KEYWORD to "let", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("dart"),
                    "void main() { var x = 1; }",
                    listOf(KEYWORD to "void", KEYWORD to "var", NUMBER to "1"),
                ),
                LanguageSample(
                    listOf("yaml", "yml"),
                    "enabled: true",
                    listOf(KEYWORD to "true"),
                ),
            )

        for (sample in samples) {
            val canonicalName = sample.names.first()
            val baseline =
                summarize(
                    sample.code,
                    TiptapCodeHighlighter.tokenize(sample.code, canonicalName),
                )
            assertEquals(sample.expected, baseline, "language=$canonicalName")
            for (alias in sample.names.drop(1)) {
                assertEquals(
                    baseline,
                    summarize(sample.code, TiptapCodeHighlighter.tokenize(sample.code, alias)),
                    "alias=$alias",
                )
            }
            val uppercase = "  ${canonicalName.uppercase()}  "
            assertEquals(
                baseline,
                summarize(sample.code, TiptapCodeHighlighter.tokenize(sample.code, uppercase)),
                "normalized=$uppercase",
            )
        }
    }

    @Test
    fun returnsEmptyForUnknownOrBlankLanguage() {
        val code = "val x = 1 // comment"
        assertTrue(TiptapCodeHighlighter.tokenize(code, null).isEmpty())
        assertTrue(TiptapCodeHighlighter.tokenize(code, "").isEmpty())
        assertTrue(TiptapCodeHighlighter.tokenize(code, "   ").isEmpty())
        assertTrue(TiptapCodeHighlighter.tokenize(code, "brainfuck").isEmpty())
        assertTrue(TiptapCodeHighlighter.tokenize("", "kotlin").isEmpty())
    }

    @Test
    fun appliesCaseRulesMemberAccessAndAnnotationBoundaries() {
        assertTrue(TiptapCodeHighlighter.tokenize("IF", "kotlin").isEmpty())
        assertEquals(
            listOf(KEYWORD to "IF"),
            summarize("IF", TiptapCodeHighlighter.tokenize("IF", "sql")),
        )
        assertEquals(
            listOf(KEYWORD to "TRUE"),
            summarize("TRUE", TiptapCodeHighlighter.tokenize("TRUE", "yaml")),
        )
        assertTrue(TiptapCodeHighlighter.tokenize("True", "json").isEmpty())

        val kotlin = "val label = user@example.com\n@Composable fun f() {}"
        assertEquals(
            listOf(KEYWORD to "val", ANNOTATION to "@Composable", KEYWORD to "fun"),
            summarize(kotlin, TiptapCodeHighlighter.tokenize(kotlin, "kotlin")),
        )

        val python = "@app.route('/')"
        assertEquals(
            listOf(ANNOTATION to "@app.route", STRING to "'/'"),
            summarize(python, TiptapCodeHighlighter.tokenize(python, "python")),
        )
    }

    @Test
    fun scansNumbersCharLiteralsAndMemberKeywords() {
        val code =
            "val nums = listOf(0xFF, 1_000, 3.14, 0b1010)\n" +
                "val c = 'x'\n" +
                "val t = obj.when\n" +
                "when (c) { else -> 1..2 }"
        assertEquals(
            listOf(
                KEYWORD to "val",
                NUMBER to "0xFF",
                NUMBER to "1_000",
                NUMBER to "3.14",
                NUMBER to "0b1010",
                KEYWORD to "val",
                STRING to "'x'",
                KEYWORD to "val",
                KEYWORD to "when",
                KEYWORD to "else",
                NUMBER to "1",
                NUMBER to "2",
            ),
            summarize(code, TiptapCodeHighlighter.tokenize(code, "kotlin")),
        )

        val escaped = "val s = \"a\\\"b\""
        assertEquals(
            listOf(KEYWORD to "val", STRING to "\"a\\\"b\""),
            summarize(escaped, TiptapCodeHighlighter.tokenize(escaped, "kotlin")),
        )
    }

    @Test
    fun handlesNestedCommentsUnclosedSpansAndRustLifetimes() {
        val nested = "/* outer /* inner */ still */ val x = 1"
        assertEquals(
            listOf(
                COMMENT to "/* outer /* inner */ still */",
                KEYWORD to "val",
                NUMBER to "1",
            ),
            summarize(nested, TiptapCodeHighlighter.tokenize(nested, "kotlin")),
        )

        val swift = "/* a /* b */ c */ let y = 2"
        assertEquals(
            listOf(COMMENT to "/* a /* b */ c */", KEYWORD to "let", NUMBER to "2"),
            summarize(swift, TiptapCodeHighlighter.tokenize(swift, "swift")),
        )

        val unclosedNested = "/* a /* b */"
        val unclosedNestedTokens = TiptapCodeHighlighter.tokenize(unclosedNested, "kotlin")
        assertEquals(listOf(COMMENT to unclosedNested), summarize(unclosedNested, unclosedNestedTokens))
        assertEquals(unclosedNested.length, unclosedNestedTokens.single().endExclusive)

        val unclosedComment = "val x = 1 /* open"
        val unclosedCommentTokens = TiptapCodeHighlighter.tokenize(unclosedComment, "kotlin")
        assertEquals(
            listOf(KEYWORD to "val", NUMBER to "1", COMMENT to "/* open"),
            summarize(unclosedComment, unclosedCommentTokens),
        )
        assertEquals(unclosedComment.length, unclosedCommentTokens.last().endExclusive)

        val unclosedString = "val s = \"oops\nval n = 2"
        val unclosedStringTokens = TiptapCodeHighlighter.tokenize(unclosedString, "kotlin")
        assertEquals(
            listOf(KEYWORD to "val", STRING to "\"oops", KEYWORD to "val", NUMBER to "2"),
            summarize(unclosedString, unclosedStringTokens),
        )
        assertEquals(
            unclosedString.indexOf('\n'),
            unclosedStringTokens.single { it.kind == STRING }.endExclusive,
        )

        val unclosedTriple = "\"\"\"abc"
        assertEquals(
            listOf(STRING to "\"\"\"abc"),
            summarize(unclosedTriple, TiptapCodeHighlighter.tokenize(unclosedTriple, "kotlin")),
        )

        val rust =
            "fn f<'a>(x: &'a str) { let c = 'x'; let s: &'static str = r#\"a\"b\"#; }"
        assertEquals(
            listOf(
                KEYWORD to "fn",
                KEYWORD to "let",
                STRING to "'x'",
                KEYWORD to "let",
                STRING to "r#\"a\"b\"#",
            ),
            summarize(rust, TiptapCodeHighlighter.tokenize(rust, "rust")),
        )
    }

    @Test
    fun cacheNormalizesAliasesAndClears() {
        val cache = TiptapCodeTokenCache()
        val code = "val x = 1"
        val expected = TiptapCodeHighlighter.tokenize(code, "kotlin")

        assertEquals(expected, cache.tokenize(code, "kt"))
        assertEquals(1, cache.cachedSize)
        assertEquals(expected, cache.tokenize(code, "  KOTLIN "))
        assertEquals(1, cache.cachedSize)

        cache.clear()
        assertEquals(0, cache.cachedSize)
    }

    @Test
    fun cacheEvictsLeastRecentlyUsedEntries() {
        var calls = 0
        val cache =
            TiptapCodeTokenCache(limit = 2) { code, _ ->
                calls++
                listOf(TiptapCodeToken(0, code.length, STRING))
            }

        cache.tokenize("a", "kotlin")
        cache.tokenize("bb", "kotlin")
        assertEquals(2, calls)
        assertEquals(2, cache.cachedSize)

        cache.tokenize("a", "kt")
        assertEquals(2, calls)

        cache.tokenize("ccc", "kotlin")
        assertEquals(3, calls)
        assertEquals(2, cache.cachedSize)

        cache.tokenize("a", "kotlin")
        assertEquals(3, calls)

        cache.tokenize("bb", "kotlin")
        assertEquals(4, calls)

        cache.tokenize("ccc", "kotlin")
        assertEquals(5, calls)
        assertEquals(2, cache.cachedSize)
    }

    @Test
    fun cacheRejectsNonPositiveLimit() {
        assertFailsWith<IllegalArgumentException> { TiptapCodeTokenCache(limit = 0) }
        assertFailsWith<IllegalArgumentException> { TiptapCodeTokenCache(limit = -1) }
    }

    @Test
    fun cacheIsolatesFailuresAndRethrowsErrors() {
        var calls = 0
        val cache =
            TiptapCodeTokenCache { code, _ ->
                calls++
                if (calls == 1) throw IllegalStateException("boom")
                listOf(TiptapCodeToken(0, code.length, KEYWORD))
            }

        assertTrue(cache.tokenize("abc", "kotlin").isEmpty())
        assertEquals(0, cache.cachedSize)

        val expected = listOf(TiptapCodeToken(0, 3, KEYWORD))
        assertEquals(expected, cache.tokenize("abc", "kotlin"))
        assertEquals(1, cache.cachedSize)
        assertEquals(expected, cache.tokenize("abc", "kotlin"))
        assertEquals(2, calls)

        val failing = TiptapCodeTokenCache { _, _ -> throw Error("fatal") }
        assertFailsWith<Error> { failing.tokenize("abc", "kotlin") }
    }

    @Test
    fun cacheFiltersInvalidOverlappingAndUnsortedTokens() {
        val code = "12345678"
        val cache =
            TiptapCodeTokenCache(
                tokenizer = { _, _ ->
                    listOf(
                        TiptapCodeToken(3, 5, STRING),
                        TiptapCodeToken(-1, 2, KEYWORD),
                        TiptapCodeToken(5, 5, NUMBER),
                        TiptapCodeToken(4, 6, COMMENT),
                        TiptapCodeToken(0, 2, KEYWORD),
                        TiptapCodeToken(8, 99, ANNOTATION),
                        TiptapCodeToken(6, 7, NUMBER),
                    )
                },
            )

        assertEquals(
            listOf(
                TiptapCodeToken(0, 2, KEYWORD),
                TiptapCodeToken(3, 5, STRING),
                TiptapCodeToken(6, 7, NUMBER),
            ),
            cache.tokenize(code, "kotlin"),
        )
        assertEquals(1, cache.cachedSize)
    }

    private fun summarize(
        code: String,
        tokens: List<TiptapCodeToken>,
    ): List<Pair<TiptapCodeTokenKind, String>> = tokens.map { it.kind to code.substring(it.start, it.endExclusive) }
}

private data class LanguageSample(
    val names: List<String>,
    val code: String,
    val expected: List<Pair<TiptapCodeTokenKind, String>>,
)
