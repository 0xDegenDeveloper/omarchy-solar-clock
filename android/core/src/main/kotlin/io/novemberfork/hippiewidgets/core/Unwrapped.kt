package io.novemberfork.hippiewidgets.core

/** License files are wrapped for a wide screen. This joins each paragraph's
 *  lines so a phone can wrap them itself, keeping every word: a list item, a
 *  rule under a heading, or less indenting still starts a line. */
fun unwrapped(text: String): String {
    val item = Regex("""([*•-]|\(\w+\)|\d+(\.\d+)*\.) .*""")
    val rule = Regex("[-=*]{3,}")
    val out = StringBuilder()
    var indent = 0
    var before = ""
    for (raw in text.lines()) {
        val line = raw.trim()
        val inset = raw.length - raw.trimStart().length
        if (line.isNotEmpty()) {
            val fresh = before.isEmpty() || inset < indent || item.matches(line) || rule.matches(line) || rule.matches(before)
            if (out.isNotEmpty()) out.append(if (before.isEmpty()) "\n\n" else if (fresh) "\n" else " ")
            out.append(line)
            if (fresh) indent = inset
        }
        before = line
    }
    return out.toString()
}
