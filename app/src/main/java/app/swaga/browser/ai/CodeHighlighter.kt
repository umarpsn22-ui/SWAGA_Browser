package app.swaga.browser.ai

/** Kind of a highlighted piece of code. */
enum class CodeToken { Keyword, Type, Literal, Str, Number, Comment, Tag }

data class CodeSpan(val start: Int, val end: Int, val kind: CodeToken)

/**
 * Small dependency-free syntax highlighter for the code blocks of AI answers. It understands comments, strings,
 * numbers, keywords, literals and capitalised type names for the most common languages; unknown languages still
 * get strings and numbers.
 */
object CodeHighlighter {
    private enum class Family { CLike, Hash, Sql, Json, Markup, Plain }

    private val common = setOf("if", "else", "for", "while", "do", "return", "break", "continue", "switch", "case", "default", "try", "catch", "finally", "throw", "new", "class", "interface", "enum", "extends", "implements", "import", "package", "public", "private", "protected", "static", "final", "const", "void", "this", "super", "in", "is", "as", "override", "abstract", "async", "await", "yield")
    private val keywords: Map<String, Set<String>> = mapOf(
        "kotlin" to setOf("fun", "val", "var", "when", "object", "companion", "data", "sealed", "suspend", "inline", "internal", "lateinit", "by", "init", "constructor", "typealias", "open", "operator", "out", "where"),
        "java" to setOf("synchronized", "volatile", "transient", "throws", "instanceof", "native", "strictfp", "var", "record", "sealed", "permits"),
        "javascript" to setOf("function", "let", "var", "typeof", "instanceof", "of", "delete", "export", "from", "with", "debugger", "get", "set"),
        "typescript" to setOf("function", "let", "var", "typeof", "instanceof", "of", "delete", "export", "from", "type", "readonly", "declare", "namespace", "keyof", "infer", "satisfies"),
        "c" to setOf("struct", "union", "typedef", "extern", "register", "volatile", "sizeof", "goto", "signed", "unsigned", "inline", "restrict"),
        "cpp" to setOf("struct", "union", "typedef", "template", "typename", "namespace", "using", "virtual", "constexpr", "nullptr", "auto", "delete", "operator", "friend", "mutable", "noexcept", "sizeof", "explicit"),
        "csharp" to setOf("var", "namespace", "using", "struct", "readonly", "sealed", "virtual", "partial", "ref", "out", "params", "lock", "foreach", "typeof", "nameof", "delegate", "event", "get", "set"),
        "go" to setOf("func", "var", "type", "struct", "map", "chan", "go", "defer", "range", "select", "fallthrough", "goto", "package"),
        "rust" to setOf("fn", "let", "mut", "impl", "trait", "struct", "enum", "match", "use", "mod", "pub", "crate", "ref", "move", "loop", "where", "unsafe", "dyn", "type", "self", "Self"),
        "swift" to setOf("func", "let", "var", "guard", "extension", "protocol", "struct", "inout", "defer", "init", "deinit", "subscript", "typealias", "where", "throws", "rethrows", "some", "any"),
        "dart" to setOf("final", "var", "late", "required", "mixin", "extension", "factory", "get", "set", "with", "on", "show", "hide", "typedef", "dynamic"),
        "php" to setOf("function", "echo", "foreach", "elseif", "endif", "namespace", "use", "global", "isset", "unset", "array", "trait", "fn", "match"),
        "python" to setOf("def", "lambda", "from", "with", "pass", "raise", "except", "global", "nonlocal", "elif", "and", "or", "not", "del", "assert", "self", "cls"),
        "ruby" to setOf("def", "end", "elsif", "unless", "until", "module", "begin", "rescue", "ensure", "then", "yield", "puts", "require", "attr_accessor", "lambda", "proc", "do", "and", "or", "not", "self"),
        "bash" to setOf("then", "fi", "elif", "esac", "done", "function", "echo", "export", "local", "source", "unset", "exit", "cd", "set", "read", "shift", "select", "until"),
        "sql" to setOf("select", "from", "where", "insert", "into", "values", "update", "set", "delete", "create", "table", "alter", "drop", "join", "left", "right", "inner", "outer", "on", "group", "by", "order", "having", "limit", "offset", "union", "distinct", "as", "and", "or", "not", "in", "is", "like", "between", "exists", "primary", "key", "foreign", "references", "index", "view", "case", "when", "then", "else", "end", "count", "sum", "avg", "min", "max"),
        "yaml" to emptySet(),
        "toml" to emptySet(),
    )
    private val literals = setOf("true", "false", "null", "nil", "None", "True", "False", "undefined", "NaN", "Infinity", "NULL", "nullptr")
    private val aliases = mapOf(
        "kt" to "kotlin", "kts" to "kotlin", "js" to "javascript", "jsx" to "javascript", "mjs" to "javascript", "ts" to "typescript", "tsx" to "typescript",
        "c++" to "cpp", "cc" to "cpp", "hpp" to "cpp", "h" to "c", "cs" to "csharp", "c#" to "csharp", "golang" to "go", "rs" to "rust",
        "py" to "python", "python3" to "python", "rb" to "ruby", "sh" to "bash", "shell" to "bash", "zsh" to "bash", "console" to "bash",
        "yml" to "yaml", "xml" to "html", "svg" to "html", "jsonc" to "json", "json5" to "json", "psql" to "sql", "mysql" to "sql", "sqlite" to "sql",
        "gradle" to "kotlin", "groovy" to "java", "scala" to "java", "dockerfile" to "bash", "makefile" to "bash", "ini" to "toml",
    )

    private fun normalise(language: String): String {
        val l = language.trim().lowercase().substringBefore(' ')
        return aliases[l] ?: l
    }

    private fun family(lang: String) = when (lang) {
        "kotlin", "java", "javascript", "typescript", "c", "cpp", "csharp", "go", "rust", "swift", "dart", "php" -> Family.CLike
        "python", "ruby", "bash", "yaml", "toml" -> Family.Hash
        "sql" -> Family.Sql
        "json" -> Family.Json
        "html", "css" -> Family.Markup
        else -> Family.Plain
    }

    fun highlight(code: String, language: String): List<CodeSpan> {
        if (code.length > 20_000) return emptyList()
        val lang = normalise(language)
        val family = family(lang)
        val words = (keywords[lang] ?: emptySet()) + if (family == Family.CLike || lang == "python" || lang == "ruby") common else emptySet()
        val spans = ArrayList<CodeSpan>()
        var i = 0
        val n = code.length
        while (i < n) {
            val c = code[i]
            when {
                family == Family.Markup && code.startsWith("<!--", i) -> {
                    val end = code.indexOf("-->", i).let { if (it < 0) n else it + 3 }
                    spans.add(CodeSpan(i, end, CodeToken.Comment)); i = end
                }
                family == Family.Markup && c == '<' && i + 1 < n && (code[i + 1].isLetter() || code[i + 1] == '/') -> {
                    var j = i + 1
                    if (code[j] == '/') j++
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '-' || code[j] == ':')) j++
                    spans.add(CodeSpan(i, j, CodeToken.Tag)); i = j
                }
                family == Family.Markup && lang == "css" && code.startsWith("/*", i) -> {
                    val end = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                    spans.add(CodeSpan(i, end, CodeToken.Comment)); i = end
                }
                family == Family.CLike && code.startsWith("//", i) -> {
                    val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                    spans.add(CodeSpan(i, end, CodeToken.Comment)); i = end
                }
                family == Family.CLike && code.startsWith("/*", i) -> {
                    val end = code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                    spans.add(CodeSpan(i, end, CodeToken.Comment)); i = end
                }
                family == Family.Hash && c == '#' -> {
                    val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                    spans.add(CodeSpan(i, end, CodeToken.Comment)); i = end
                }
                family == Family.Sql && code.startsWith("--", i) -> {
                    val end = code.indexOf('\n', i).let { if (it < 0) n else it }
                    spans.add(CodeSpan(i, end, CodeToken.Comment)); i = end
                }
                c == '"' || c == '\'' || (c == '`' && family != Family.Hash && family != Family.Sql) -> {
                    if (lang == "kotlin" && code.startsWith("\"\"\"", i)) {
                        val end = code.indexOf("\"\"\"", i + 3).let { if (it < 0) n else it + 3 }
                        spans.add(CodeSpan(i, end, CodeToken.Str)); i = end
                    } else {
                        var j = i + 1
                        while (j < n && code[j] != c && !(code[j] == '\n' && c != '`')) {
                            if (code[j] == '\\' && j + 1 < n) j++
                            j++
                        }
                        val end = if (j < n && code[j] == c) j + 1 else j
                        spans.add(CodeSpan(i, end, CodeToken.Str)); i = end
                    }
                }
                c.isDigit() || (c == '.' && i + 1 < n && code[i + 1].isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit())) -> {
                    if (i > 0 && (code[i - 1].isLetter() || code[i - 1] == '_')) { i++; continue }
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '.' || code[j] == '_')) j++
                    spans.add(CodeSpan(i, j, CodeToken.Number)); i = j
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    var j = i + 1
                    while (j < n && (code[j].isLetterOrDigit() || code[j] == '_' || code[j] == '$')) j++
                    val word = code.substring(i, j)
                    val key = if (family == Family.Sql) word.lowercase() else word
                    when {
                        word in literals -> spans.add(CodeSpan(i, j, CodeToken.Literal))
                        key in words -> spans.add(CodeSpan(i, j, CodeToken.Keyword))
                        family != Family.Plain && family != Family.Json && family != Family.Markup && word.length > 1 && word[0].isUpperCase() && word.any { it.isLowerCase() } ->
                            spans.add(CodeSpan(i, j, CodeToken.Type))
                    }
                    i = j
                }
                else -> i++
            }
        }
        return spans
    }
}
