package com.github.woodsmarshes.chat.core.document

enum class TiptapCodeTokenKind {
    KEYWORD,
    STRING,
    NUMBER,
    COMMENT,
    ANNOTATION,
}

data class TiptapCodeToken(
    val start: Int,
    val endExclusive: Int,
    val kind: TiptapCodeTokenKind,
)

object TiptapCodeHighlighter {
    fun tokenize(
        code: String,
        language: String?,
    ): List<TiptapCodeToken> {
        val spec = languageSpec(language) ?: return emptyList()
        val n = code.length
        if (n == 0) return emptyList()
        val tokens = ArrayList<TiptapCodeToken>()
        var i = 0
        while (i < n) {
            val c = code[i]
            if (c.isWhitespace()) {
                i++
                continue
            }

            val lineCommentPrefix = spec.lineCommentPrefix
            if (
                lineCommentPrefix != null &&
                code.startsWith(lineCommentPrefix, i) &&
                (
                    lineCommentPrefix != "#" ||
                        !spec.hashCommentBoundary ||
                        hashBoundaryAllows(code, i)
                )
            ) {
                val end = scanLineComment(code, i)
                tokens.add(TiptapCodeToken(i, end, TiptapCodeTokenKind.COMMENT))
                i = end
                continue
            }

            if (spec.blockComments && c == '/' && i + 1 < n && code[i + 1] == '*') {
                val end = scanBlockComment(code, i, spec.nestedBlockComments)
                tokens.add(TiptapCodeToken(i, end, TiptapCodeTokenKind.COMMENT))
                i = end
                continue
            }

            if (c == '`' && spec.backtick == BacktickMode.IDENTIFIER) {
                i = scanBacktickIdentifier(code, i)
                continue
            }

            if (spec == CodeLanguage.SQL && (c == '"' || c == '`')) {
                i = scanDelimited(code, i, c, escapes = false, doubled = true, multiline = true)
                continue
            }

            val stringEnd = scanStringAt(code, i, spec)
            if (stringEnd > i) {
                tokens.add(TiptapCodeToken(i, stringEnd, TiptapCodeTokenKind.STRING))
                i = stringEnd
                continue
            }

            if (spec == CodeLanguage.CSHARP && c == '@' && i + 1 < n && isIdentifierStart(code[i + 1])) {
                i += 2
                while (i < n && isIdentifierPart(code[i])) i++
                continue
            }

            if (
                spec.annotations &&
                c == '@' &&
                (i == 0 || !isIdentifierPart(code[i - 1])) &&
                i + 1 < n &&
                isIdentifierStart(code[i + 1])
            ) {
                var end = i + 2
                while (end < n && isIdentifierPart(code[end])) end++
                while (end + 1 < n && code[end] == '.' && isIdentifierStart(code[end + 1])) {
                    end += 2
                    while (end < n && isIdentifierPart(code[end])) end++
                }
                tokens.add(TiptapCodeToken(i, end, TiptapCodeTokenKind.ANNOTATION))
                i = end
                continue
            }

            if (
                c in '0'..'9' ||
                (
                    c == '.' &&
                        (i == 0 || code[i - 1] != '.') &&
                        i + 1 < n &&
                        code[i + 1] in '0'..'9'
                )
            ) {
                val end = scanNumber(code, i, spec.numericSuffixes)
                tokens.add(TiptapCodeToken(i, end, TiptapCodeTokenKind.NUMBER))
                i = end
                continue
            }

            if (isIdentifierStart(c)) {
                var end = i + 1
                while (end < n && isIdentifierPart(code[end])) end++
                val word = code.substring(i, end)
                if (
                    spec.isKeyword(word) &&
                    !isMemberAccess(code, i) &&
                    !(spec == CodeLanguage.RUST && i > 0 && code[i - 1] == '\'')
                ) {
                    tokens.add(TiptapCodeToken(i, end, TiptapCodeTokenKind.KEYWORD))
                }
                i = end
                continue
            }

            i++
        }
        return tokens
    }
}

class TiptapCodeTokenCache(
    limit: Int = 64,
    private val tokenizer: (String, String?) -> List<TiptapCodeToken> = { code, language ->
        TiptapCodeHighlighter.tokenize(code, language)
    },
) {
    init {
        require(limit > 0) { "limit must be positive: $limit" }
    }

    // shortcut: cache is not synchronized; synchronize externally if shared across threads.
    private val capacity = limit
    private val entries = LinkedHashMap<TokenCacheKey, List<TiptapCodeToken>>()

    internal val cachedSize: Int
        get() = entries.size

    fun tokenize(
        code: String,
        language: String?,
    ): List<TiptapCodeToken> {
        val key = TokenCacheKey(canonicalLanguageKey(language), code)
        val cached = entries.remove(key)
        if (cached != null) {
            entries[key] = cached
            return cached
        }
        val rawTokens =
            try {
                tokenizer(code, language)
            } catch (error: Throwable) {
                if (error is Error) throw error
                return emptyList()
            }
        val safeTokens = sanitizeTokens(code.length, rawTokens)
        entries[key] = safeTokens
        while (entries.size > capacity) {
            entries.remove(entries.keys.first())
        }
        return safeTokens
    }

    fun clear() {
        entries.clear()
    }
}

private data class TokenCacheKey(
    val language: String,
    val code: String,
)

private enum class BacktickMode { NONE, TEMPLATE, RAW, IDENTIFIER }

private enum class CodeLanguage(
    val keywords: Set<String>,
    val ignoreKeywordCase: Boolean = false,
    val lineCommentPrefix: String? = null,
    val hashCommentBoundary: Boolean = false,
    val blockComments: Boolean = false,
    val nestedBlockComments: Boolean = false,
    val doubleQuoteStrings: Boolean = true,
    val doubleQuoteMultiline: Boolean = false,
    val singleQuoteStrings: Boolean = false,
    val singleQuoteEscapes: Boolean = true,
    val singleQuoteDoubled: Boolean = false,
    val singleQuoteMultiline: Boolean = false,
    val tripleDoubleQuotes: Boolean = false,
    val tripleSingleQuotes: Boolean = false,
    val tripleQuoteEscapes: Boolean = true,
    val backtick: BacktickMode = BacktickMode.NONE,
    val annotations: Boolean = false,
    val numericSuffixes: String = "",
) {
    KOTLIN(
        keywords =
            setOf(
                "abstract",
                "actual",
                "annotation",
                "as",
                "break",
                "by",
                "catch",
                "class",
                "companion",
                "const",
                "constructor",
                "continue",
                "crossinline",
                "do",
                "else",
                "enum",
                "expect",
                "external",
                "false",
                "final",
                "finally",
                "for",
                "fun",
                "if",
                "import",
                "in",
                "infix",
                "init",
                "inline",
                "inner",
                "interface",
                "internal",
                "is",
                "lateinit",
                "noinline",
                "null",
                "object",
                "open",
                "operator",
                "out",
                "override",
                "package",
                "private",
                "protected",
                "public",
                "reified",
                "return",
                "sealed",
                "super",
                "suspend",
                "tailrec",
                "this",
                "throw",
                "true",
                "try",
                "typealias",
                "typeof",
                "val",
                "var",
                "vararg",
                "when",
                "where",
                "while",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        nestedBlockComments = true,
        singleQuoteStrings = true,
        tripleDoubleQuotes = true,
        tripleQuoteEscapes = false,
        backtick = BacktickMode.IDENTIFIER,
        annotations = true,
        numericSuffixes = "ulf",
    ),
    JAVA(
        keywords =
            setOf(
                "abstract",
                "assert",
                "boolean",
                "break",
                "byte",
                "case",
                "catch",
                "char",
                "class",
                "const",
                "continue",
                "default",
                "do",
                "double",
                "else",
                "enum",
                "extends",
                "false",
                "final",
                "finally",
                "float",
                "for",
                "goto",
                "if",
                "implements",
                "import",
                "instanceof",
                "int",
                "interface",
                "long",
                "native",
                "new",
                "null",
                "package",
                "permits",
                "private",
                "protected",
                "public",
                "record",
                "return",
                "sealed",
                "short",
                "static",
                "strictfp",
                "super",
                "switch",
                "synchronized",
                "this",
                "throw",
                "throws",
                "transient",
                "true",
                "try",
                "var",
                "void",
                "volatile",
                "while",
                "yield",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        singleQuoteStrings = true,
        tripleDoubleQuotes = true,
        annotations = true,
        numericSuffixes = "lfd",
    ),
    JAVASCRIPT(
        keywords =
            setOf(
                "async",
                "await",
                "break",
                "case",
                "catch",
                "class",
                "const",
                "continue",
                "debugger",
                "default",
                "delete",
                "do",
                "else",
                "export",
                "extends",
                "false",
                "finally",
                "for",
                "from",
                "function",
                "if",
                "import",
                "in",
                "instanceof",
                "let",
                "new",
                "null",
                "of",
                "return",
                "static",
                "super",
                "switch",
                "this",
                "throw",
                "true",
                "try",
                "typeof",
                "undefined",
                "var",
                "void",
                "while",
                "with",
                "yield",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        singleQuoteStrings = true,
        backtick = BacktickMode.TEMPLATE,
        annotations = true,
        numericSuffixes = "n",
    ),
    TYPESCRIPT(
        keywords =
            setOf(
                "abstract",
                "any",
                "as",
                "async",
                "await",
                "boolean",
                "break",
                "case",
                "catch",
                "class",
                "const",
                "continue",
                "debugger",
                "declare",
                "default",
                "delete",
                "do",
                "else",
                "enum",
                "export",
                "extends",
                "false",
                "finally",
                "for",
                "from",
                "function",
                "if",
                "implements",
                "import",
                "in",
                "infer",
                "instanceof",
                "interface",
                "is",
                "keyof",
                "let",
                "namespace",
                "never",
                "new",
                "null",
                "number",
                "of",
                "override",
                "private",
                "protected",
                "public",
                "readonly",
                "return",
                "satisfies",
                "static",
                "string",
                "super",
                "switch",
                "this",
                "throw",
                "true",
                "try",
                "type",
                "typeof",
                "undefined",
                "unknown",
                "var",
                "void",
                "while",
                "with",
                "yield",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        singleQuoteStrings = true,
        backtick = BacktickMode.TEMPLATE,
        annotations = true,
        numericSuffixes = "n",
    ),
    PYTHON(
        keywords =
            setOf(
                "False",
                "None",
                "True",
                "and",
                "as",
                "assert",
                "async",
                "await",
                "break",
                "class",
                "continue",
                "def",
                "del",
                "elif",
                "else",
                "except",
                "finally",
                "for",
                "from",
                "global",
                "if",
                "import",
                "in",
                "is",
                "lambda",
                "nonlocal",
                "not",
                "or",
                "pass",
                "raise",
                "return",
                "try",
                "while",
                "with",
                "yield",
            ),
        lineCommentPrefix = "#",
        singleQuoteStrings = true,
        tripleDoubleQuotes = true,
        tripleSingleQuotes = true,
        annotations = true,
        numericSuffixes = "j",
    ),
    JSON(
        keywords = setOf("true", "false", "null"),
    ),
    SQL(
        keywords =
            setOf(
                "add",
                "all",
                "alter",
                "and",
                "any",
                "as",
                "asc",
                "begin",
                "between",
                "bigint",
                "blob",
                "bool",
                "boolean",
                "by",
                "case",
                "char",
                "check",
                "column",
                "commit",
                "constraint",
                "create",
                "cross",
                "database",
                "date",
                "decimal",
                "default",
                "delete",
                "desc",
                "distinct",
                "double",
                "drop",
                "else",
                "end",
                "exists",
                "false",
                "float",
                "foreign",
                "from",
                "full",
                "group",
                "having",
                "if",
                "in",
                "index",
                "inner",
                "insert",
                "int",
                "integer",
                "into",
                "is",
                "join",
                "key",
                "left",
                "like",
                "limit",
                "not",
                "null",
                "numeric",
                "offset",
                "on",
                "or",
                "order",
                "outer",
                "primary",
                "real",
                "references",
                "replace",
                "returning",
                "right",
                "rollback",
                "select",
                "set",
                "smallint",
                "table",
                "text",
                "then",
                "time",
                "timestamp",
                "to",
                "transaction",
                "true",
                "union",
                "unique",
                "update",
                "using",
                "values",
                "varchar",
                "view",
                "when",
                "where",
                "with",
            ),
        ignoreKeywordCase = true,
        lineCommentPrefix = "--",
        blockComments = true,
        doubleQuoteStrings = false,
        singleQuoteStrings = true,
        singleQuoteEscapes = false,
        singleQuoteDoubled = true,
        singleQuoteMultiline = true,
    ),
    SHELL(
        keywords =
            setOf(
                "case",
                "coproc",
                "do",
                "done",
                "elif",
                "else",
                "esac",
                "fi",
                "for",
                "function",
                "if",
                "in",
                "select",
                "then",
                "time",
                "until",
                "while",
            ),
        lineCommentPrefix = "#",
        hashCommentBoundary = true,
        doubleQuoteMultiline = true,
        singleQuoteStrings = true,
        singleQuoteEscapes = false,
        singleQuoteMultiline = true,
    ),
    C(
        keywords =
            setOf(
                "_Alignas",
                "_Alignof",
                "_Atomic",
                "_Bool",
                "_Complex",
                "_Generic",
                "_Imaginary",
                "_Noreturn",
                "_Static_assert",
                "_Thread_local",
                "auto",
                "bool",
                "break",
                "case",
                "char",
                "const",
                "continue",
                "default",
                "do",
                "double",
                "else",
                "enum",
                "extern",
                "false",
                "float",
                "for",
                "goto",
                "if",
                "inline",
                "int",
                "long",
                "nullptr",
                "register",
                "restrict",
                "return",
                "short",
                "signed",
                "sizeof",
                "static",
                "struct",
                "switch",
                "true",
                "typedef",
                "union",
                "unsigned",
                "void",
                "volatile",
                "while",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        singleQuoteStrings = true,
        numericSuffixes = "ulf",
    ),
    CPP(
        keywords =
            setOf(
                "_Alignas",
                "_Alignof",
                "_Atomic",
                "_Bool",
                "_Complex",
                "_Generic",
                "_Imaginary",
                "_Noreturn",
                "_Static_assert",
                "_Thread_local",
                "alignas",
                "alignof",
                "and",
                "and_eq",
                "asm",
                "auto",
                "bitand",
                "bitor",
                "bool",
                "break",
                "case",
                "catch",
                "char",
                "char8_t",
                "char16_t",
                "char32_t",
                "class",
                "compl",
                "concept",
                "const",
                "consteval",
                "constexpr",
                "constinit",
                "const_cast",
                "continue",
                "co_await",
                "co_return",
                "co_yield",
                "decltype",
                "default",
                "delete",
                "do",
                "double",
                "dynamic_cast",
                "else",
                "enum",
                "explicit",
                "export",
                "extern",
                "false",
                "final",
                "float",
                "for",
                "friend",
                "goto",
                "if",
                "inline",
                "int",
                "long",
                "mutable",
                "namespace",
                "new",
                "noexcept",
                "not",
                "not_eq",
                "nullptr",
                "operator",
                "or",
                "or_eq",
                "override",
                "private",
                "protected",
                "public",
                "register",
                "reinterpret_cast",
                "requires",
                "restrict",
                "return",
                "short",
                "signed",
                "sizeof",
                "static",
                "static_assert",
                "static_cast",
                "struct",
                "switch",
                "template",
                "this",
                "thread_local",
                "throw",
                "true",
                "try",
                "typedef",
                "typeid",
                "typename",
                "union",
                "unsigned",
                "using",
                "virtual",
                "void",
                "volatile",
                "wchar_t",
                "while",
                "xor",
                "xor_eq",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        singleQuoteStrings = true,
        numericSuffixes = "ulf",
    ),
    CSHARP(
        keywords =
            setOf(
                "abstract",
                "as",
                "async",
                "await",
                "base",
                "bool",
                "break",
                "byte",
                "case",
                "catch",
                "char",
                "checked",
                "class",
                "const",
                "continue",
                "decimal",
                "default",
                "delegate",
                "do",
                "double",
                "dynamic",
                "else",
                "enum",
                "event",
                "explicit",
                "extern",
                "false",
                "finally",
                "fixed",
                "float",
                "for",
                "foreach",
                "goto",
                "if",
                "implicit",
                "in",
                "init",
                "int",
                "interface",
                "internal",
                "is",
                "lock",
                "long",
                "nameof",
                "namespace",
                "new",
                "null",
                "object",
                "operator",
                "out",
                "override",
                "params",
                "partial",
                "private",
                "protected",
                "public",
                "readonly",
                "record",
                "ref",
                "return",
                "sbyte",
                "sealed",
                "short",
                "sizeof",
                "stackalloc",
                "static",
                "string",
                "struct",
                "switch",
                "this",
                "throw",
                "true",
                "try",
                "typeof",
                "uint",
                "ulong",
                "unchecked",
                "unsafe",
                "ushort",
                "using",
                "var",
                "virtual",
                "void",
                "volatile",
                "when",
                "where",
                "while",
                "with",
                "yield",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        singleQuoteStrings = true,
        tripleDoubleQuotes = true,
        tripleQuoteEscapes = false,
        numericSuffixes = "ulfdm",
    ),
    GO(
        keywords =
            setOf(
                "break",
                "case",
                "chan",
                "const",
                "continue",
                "default",
                "defer",
                "else",
                "fallthrough",
                "false",
                "for",
                "func",
                "go",
                "goto",
                "if",
                "import",
                "interface",
                "iota",
                "map",
                "nil",
                "package",
                "range",
                "return",
                "select",
                "struct",
                "switch",
                "true",
                "type",
                "var",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        singleQuoteStrings = true,
        backtick = BacktickMode.RAW,
        numericSuffixes = "i",
    ),
    RUST(
        keywords =
            setOf(
                "Self",
                "as",
                "async",
                "await",
                "box",
                "break",
                "const",
                "continue",
                "crate",
                "dyn",
                "else",
                "enum",
                "extern",
                "false",
                "fn",
                "for",
                "if",
                "impl",
                "in",
                "let",
                "loop",
                "macro",
                "match",
                "mod",
                "move",
                "mut",
                "pub",
                "ref",
                "return",
                "self",
                "static",
                "struct",
                "super",
                "trait",
                "true",
                "try",
                "type",
                "union",
                "unsafe",
                "use",
                "where",
                "while",
                "yield",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        nestedBlockComments = true,
        numericSuffixes = "uifsze",
    ),
    SWIFT(
        keywords =
            setOf(
                "Any",
                "Self",
                "actor",
                "any",
                "as",
                "associatedtype",
                "async",
                "await",
                "break",
                "case",
                "catch",
                "class",
                "continue",
                "convenience",
                "default",
                "defer",
                "deinit",
                "do",
                "dynamic",
                "else",
                "enum",
                "extension",
                "fallthrough",
                "false",
                "fileprivate",
                "final",
                "for",
                "func",
                "get",
                "guard",
                "if",
                "import",
                "in",
                "indirect",
                "infix",
                "init",
                "inout",
                "internal",
                "is",
                "lazy",
                "let",
                "mutating",
                "nil",
                "nonmutating",
                "open",
                "operator",
                "optional",
                "override",
                "postfix",
                "prefix",
                "private",
                "protocol",
                "public",
                "repeat",
                "required",
                "rethrows",
                "return",
                "self",
                "set",
                "some",
                "static",
                "struct",
                "subscript",
                "super",
                "switch",
                "throw",
                "throws",
                "true",
                "try",
                "typealias",
                "unowned",
                "var",
                "weak",
                "where",
                "while",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        nestedBlockComments = true,
        tripleDoubleQuotes = true,
        backtick = BacktickMode.IDENTIFIER,
        annotations = true,
    ),
    DART(
        keywords =
            setOf(
                "abstract",
                "as",
                "assert",
                "async",
                "await",
                "base",
                "break",
                "case",
                "catch",
                "class",
                "const",
                "continue",
                "covariant",
                "default",
                "deferred",
                "do",
                "dynamic",
                "else",
                "enum",
                "export",
                "extends",
                "extension",
                "external",
                "factory",
                "false",
                "final",
                "finally",
                "for",
                "get",
                "hide",
                "if",
                "implements",
                "import",
                "in",
                "interface",
                "is",
                "late",
                "library",
                "mixin",
                "new",
                "null",
                "on",
                "operator",
                "part",
                "required",
                "rethrow",
                "return",
                "sealed",
                "set",
                "show",
                "static",
                "super",
                "switch",
                "sync",
                "this",
                "throw",
                "true",
                "try",
                "typedef",
                "var",
                "void",
                "when",
                "while",
                "with",
                "yield",
            ),
        lineCommentPrefix = "//",
        blockComments = true,
        nestedBlockComments = true,
        singleQuoteStrings = true,
        tripleDoubleQuotes = true,
        tripleSingleQuotes = true,
        annotations = true,
    ),
    YAML(
        keywords = setOf("true", "false", "null"),
        ignoreKeywordCase = true,
        lineCommentPrefix = "#",
        hashCommentBoundary = true,
        doubleQuoteMultiline = true,
        singleQuoteStrings = true,
        singleQuoteEscapes = false,
        singleQuoteDoubled = true,
        singleQuoteMultiline = true,
    ),
    ;

    private val comparisonKeywords: Set<String> =
        if (ignoreKeywordCase) keywords.map { it.lowercase() }.toSet() else keywords

    fun isKeyword(word: String): Boolean = if (ignoreKeywordCase) word.lowercase() in comparisonKeywords else word in keywords
}

private val LANGUAGE_BY_NAME: Map<String, CodeLanguage> =
    mapOf(
        "kotlin" to CodeLanguage.KOTLIN,
        "kt" to CodeLanguage.KOTLIN,
        "java" to CodeLanguage.JAVA,
        "javascript" to CodeLanguage.JAVASCRIPT,
        "js" to CodeLanguage.JAVASCRIPT,
        "jsx" to CodeLanguage.JAVASCRIPT,
        "typescript" to CodeLanguage.TYPESCRIPT,
        "ts" to CodeLanguage.TYPESCRIPT,
        "tsx" to CodeLanguage.TYPESCRIPT,
        "python" to CodeLanguage.PYTHON,
        "py" to CodeLanguage.PYTHON,
        "json" to CodeLanguage.JSON,
        "sql" to CodeLanguage.SQL,
        "shell" to CodeLanguage.SHELL,
        "sh" to CodeLanguage.SHELL,
        "bash" to CodeLanguage.SHELL,
        "zsh" to CodeLanguage.SHELL,
        "c" to CodeLanguage.C,
        "cpp" to CodeLanguage.CPP,
        "c++" to CodeLanguage.CPP,
        "cc" to CodeLanguage.CPP,
        "cxx" to CodeLanguage.CPP,
        "hpp" to CodeLanguage.CPP,
        "csharp" to CodeLanguage.CSHARP,
        "cs" to CodeLanguage.CSHARP,
        "go" to CodeLanguage.GO,
        "rust" to CodeLanguage.RUST,
        "swift" to CodeLanguage.SWIFT,
        "dart" to CodeLanguage.DART,
        "yaml" to CodeLanguage.YAML,
        "yml" to CodeLanguage.YAML,
    )

private fun normalizeLanguage(language: String?): String = language?.trim()?.lowercase().orEmpty()

private fun languageSpec(language: String?): CodeLanguage? = LANGUAGE_BY_NAME[normalizeLanguage(language)]

private fun canonicalLanguageKey(language: String?): String {
    val normalized = normalizeLanguage(language)
    return LANGUAGE_BY_NAME[normalized]?.name ?: normalized
}

private fun sanitizeTokens(
    codeLength: Int,
    tokens: List<TiptapCodeToken>,
): List<TiptapCodeToken> {
    if (tokens.isEmpty()) return emptyList()
    val ordered = tokens.sortedBy { it.start }
    val result = ArrayList<TiptapCodeToken>(ordered.size)
    var lastEnd = 0
    for (token in ordered) {
        if (token.start < 0 || token.endExclusive <= token.start || token.endExclusive > codeLength) {
            continue
        }
        if (token.start < lastEnd) continue
        result.add(token)
        lastEnd = token.endExclusive
    }
    return result
}

private fun scanLineComment(
    code: String,
    start: Int,
): Int {
    var i = start
    while (i < code.length && code[i] != '\n' && code[i] != '\r') i++
    return i
}

private fun scanBlockComment(
    code: String,
    start: Int,
    nested: Boolean,
): Int {
    val n = code.length
    if (!nested) {
        val close = code.indexOf("*/", start + 2)
        return if (close < 0) n else close + 2
    }
    var depth = 1
    var i = start + 2
    while (i < n) {
        if (i + 1 < n) {
            val first = code[i]
            val second = code[i + 1]
            if (first == '/' && second == '*') {
                depth++
                i += 2
                continue
            }
            if (first == '*' && second == '/') {
                depth--
                i += 2
                if (depth == 0) return i
                continue
            }
        }
        i++
    }
    return n
}

private fun scanStringAt(
    code: String,
    start: Int,
    spec: CodeLanguage,
): Int {
    val n = code.length
    val c = code[start]

    if (spec == CodeLanguage.CSHARP) {
        if (c == '@' && start + 2 < n && code[start + 1] == '$' && code[start + 2] == '"') {
            return if (isTripleAt(code, start + 2, '"')) {
                scanTriple(code, start + 2, '"', escapes = false)
            } else {
                scanDelimited(code, start + 2, '"', escapes = false, doubled = true, multiline = true)
            }
        }
        if (c == '$' && start + 2 < n && code[start + 1] == '@' && code[start + 2] == '"') {
            return if (isTripleAt(code, start + 2, '"')) {
                scanTriple(code, start + 2, '"', escapes = false)
            } else {
                scanDelimited(code, start + 2, '"', escapes = false, doubled = true, multiline = true)
            }
        }
        if (c == '@' && start + 1 < n && code[start + 1] == '"') {
            return if (isTripleAt(code, start + 1, '"')) {
                scanTriple(code, start + 1, '"', escapes = false)
            } else {
                scanDelimited(code, start + 1, '"', escapes = false, doubled = true, multiline = true)
            }
        }
        if (c == '$' && start + 1 < n && code[start + 1] == '"') {
            return if (isTripleAt(code, start + 1, '"')) {
                scanTriple(code, start + 1, '"', escapes = false)
            } else {
                scanDelimited(code, start + 1, '"', escapes = true, doubled = false, multiline = false)
            }
        }
    }

    if (spec == CodeLanguage.RUST && (c == 'r' || (c == 'b' && start + 1 < n && code[start + 1] == 'r'))) {
        val rustRawEnd = scanRustRawString(code, start)
        if (rustRawEnd > start) return rustRawEnd
    }

    if (spec == CodeLanguage.PYTHON) {
        val quoteIndex = pythonQuoteIndex(code, start)
        if (quoteIndex > start) return scanPythonQuoted(code, quoteIndex)
    }

    if (spec == CodeLanguage.DART && c == 'r' && start + 1 < n) {
        val quote = code[start + 1]
        if (quote == '"' || quote == '\'') {
            return if (isTripleAt(code, start + 1, quote)) {
                scanTriple(code, start + 1, quote, escapes = false)
            } else {
                scanDelimited(code, start + 1, quote, escapes = false, doubled = false, multiline = false)
            }
        }
    }

    if (c == '`') {
        return when (spec.backtick) {
            BacktickMode.TEMPLATE -> {
                scanDelimited(code, start, '`', escapes = true, doubled = false, multiline = true)
            }

            BacktickMode.RAW -> {
                scanDelimited(code, start, '`', escapes = false, doubled = false, multiline = true)
            }

            else -> {
                -1
            }
        }
    }

    if (c == '"' && spec.doubleQuoteStrings) {
        if (spec.tripleDoubleQuotes && isTripleAt(code, start, '"')) {
            return scanTriple(code, start, '"', spec.tripleQuoteEscapes)
        }
        return scanDelimited(
            code,
            start,
            '"',
            escapes = true,
            doubled = false,
            multiline = spec.doubleQuoteMultiline,
        )
    }

    if (c == '\'') {
        if (spec.tripleSingleQuotes && isTripleAt(code, start, '\'')) {
            return scanTriple(code, start, '\'', spec.tripleQuoteEscapes)
        }
        if (spec.singleQuoteStrings) {
            return scanDelimited(
                code,
                start,
                '\'',
                escapes = spec.singleQuoteEscapes,
                doubled = spec.singleQuoteDoubled,
                multiline = spec.singleQuoteMultiline,
            )
        }
        if (spec == CodeLanguage.RUST && looksLikeRustChar(code, start)) {
            return scanDelimited(code, start, '\'', escapes = true, doubled = false, multiline = false)
        }
    }

    return -1
}

private fun scanDelimited(
    code: String,
    start: Int,
    quote: Char,
    escapes: Boolean,
    doubled: Boolean,
    multiline: Boolean,
): Int {
    val n = code.length
    var i = start + 1
    while (i < n) {
        val c = code[i]
        if (escapes && c == '\\') {
            i += 2
            continue
        }
        if (c == quote) {
            if (doubled && i + 1 < n && code[i + 1] == quote) {
                i += 2
                continue
            }
            return i + 1
        }
        if (!multiline && (c == '\n' || c == '\r')) return i
        i++
    }
    return n
}

private fun scanTriple(
    code: String,
    start: Int,
    quote: Char,
    escapes: Boolean,
): Int {
    val n = code.length
    var i = start + 3
    while (i < n) {
        if (escapes && code[i] == '\\') {
            i += 2
            continue
        }
        if (code[i] == quote && i + 2 < n && code[i + 1] == quote && code[i + 2] == quote) {
            return i + 3
        }
        i++
    }
    return n
}

private fun isTripleAt(
    code: String,
    index: Int,
    quote: Char,
): Boolean =
    index + 2 < code.length &&
        code[index] == quote &&
        code[index + 1] == quote &&
        code[index + 2] == quote

private fun pythonQuoteIndex(
    code: String,
    start: Int,
): Int {
    val n = code.length
    var index = start
    var prefixLength = 0
    while (index < n && prefixLength < 2 && code[index].lowercaseChar() in "rubf") {
        index++
        prefixLength++
    }
    if (prefixLength == 0 || index >= n) return -1
    return if (code[index] == '"' || code[index] == '\'') index else -1
}

private fun scanPythonQuoted(
    code: String,
    quoteIndex: Int,
): Int {
    val quote = code[quoteIndex]
    if (isTripleAt(code, quoteIndex, quote)) {
        return scanTriple(code, quoteIndex, quote, escapes = true)
    }
    return scanDelimited(code, quoteIndex, quote, escapes = true, doubled = false, multiline = false)
}

private fun scanRustRawString(
    code: String,
    start: Int,
): Int {
    val n = code.length
    var i = start
    if (code[i] == 'b') i++
    if (i >= n || code[i] != 'r') return -1
    i++
    var hashes = 0
    while (i < n && code[i] == '#') {
        hashes++
        i++
    }
    if (i >= n || code[i] != '"') return -1
    i++
    while (i < n) {
        if (code[i] == '"') {
            var end = i + 1
            var closingHashes = 0
            while (end < n && closingHashes < hashes && code[end] == '#') {
                closingHashes++
                end++
            }
            if (closingHashes == hashes) return end
        }
        i++
    }
    return n
}

private fun looksLikeRustChar(
    code: String,
    start: Int,
): Boolean {
    val next = start + 1
    if (next >= code.length) return false
    if (code[next] == '\\') return true
    return next + 1 < code.length && code[next + 1] == '\''
}

private fun scanBacktickIdentifier(
    code: String,
    start: Int,
): Int {
    val n = code.length
    var i = start + 1
    while (i < n && code[i] != '`' && code[i] != '\n' && code[i] != '\r') i++
    return if (i < n && code[i] == '`') i + 1 else i
}

private fun scanNumber(
    code: String,
    start: Int,
    suffixes: String,
): Int {
    val n = code.length
    var i = start
    if (code[i] == '.') {
        i = consumeDecimalDigits(code, i + 1)
        i = consumeExponent(code, i)
        return consumeNumericSuffix(code, i, suffixes)
    }
    if (code[i] == '0' && i + 2 < n) {
        val prefix = code[i + 1].lowercaseChar()
        val base =
            when (prefix) {
                'x' -> 16
                'b' -> 2
                'o' -> 8
                else -> 0
            }
        val first = code[i + 2]
        if (base != 0 && (isBaseDigit(first, base) || first == '_')) {
            i += 2
            while (i < n && (isBaseDigit(code[i], base) || code[i] == '_')) i++
            return consumeNumericSuffix(code, i, suffixes)
        }
    }
    i = consumeDecimalDigits(code, i)
    if (i < n && code[i] == '.') {
        val next = if (i + 1 < n) code[i + 1] else null
        if (next != null && next in '0'..'9') {
            i = consumeDecimalDigits(code, i + 1)
        } else if (next == null || (next != '.' && !isIdentifierStart(next) && next != '_')) {
            i++
        }
    }
    i = consumeExponent(code, i)
    return consumeNumericSuffix(code, i, suffixes)
}

private fun consumeDecimalDigits(
    code: String,
    start: Int,
): Int {
    var i = start
    while (i < code.length && (code[i] in '0'..'9' || code[i] == '_')) i++
    return i
}

private fun consumeExponent(
    code: String,
    start: Int,
): Int {
    val n = code.length
    if (start >= n || code[start].lowercaseChar() != 'e') return start
    var i = start + 1
    if (i < n && (code[i] == '+' || code[i] == '-')) i++
    if (i >= n || code[i] !in '0'..'9') return start
    i++
    while (i < n && (code[i] in '0'..'9' || code[i] == '_')) i++
    return i
}

private fun consumeNumericSuffix(
    code: String,
    start: Int,
    suffixes: String,
): Int {
    val n = code.length
    if (start >= n || suffixes.isEmpty()) return start
    if (code[start].lowercaseChar() !in suffixes) return start
    var i = start + 1
    while (i < n && (code[i].lowercaseChar() in suffixes || code[i] in '0'..'9')) i++
    return i
}

private fun isBaseDigit(
    c: Char,
    base: Int,
): Boolean =
    when (base) {
        2 -> c == '0' || c == '1'
        8 -> c in '0'..'7'
        16 -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
        else -> false
    }

private fun isIdentifierStart(c: Char): Boolean = c.isLetter() || c == '_' || c == '$'

private fun isIdentifierPart(c: Char): Boolean = c.isLetterOrDigit() || c == '_' || c == '$'

private fun isMemberAccess(
    code: String,
    start: Int,
): Boolean {
    var i = start - 1
    while (i >= 0 && code[i].isWhitespace()) i--
    return i >= 0 && code[i] == '.'
}

private fun hashBoundaryAllows(
    code: String,
    index: Int,
): Boolean {
    if (index == 0) return true
    val previous = code[index - 1]
    return previous.isWhitespace() || previous in ";|&()<>"
}
