package dev.sai.collectionplayer.instagram

private val NOISE = Regex("""https?://\S+|[#@][\p{L}\p{M}\p{N}_.]+|\[[^\]]*\]""")
private val EMOJI = Regex("""[\p{So}\x{1F3FB}-\x{1F3FF}\x{200D}\x{FE0F}\x{20E3}]""")
private val BREAK = Regex("""\||•|[.!?]+(\s|$)""")
private val SPACES = Regex("""\s+""")
private val EDGES = charArrayOf(' ', '-', '–', '—', ':', ';', ',', '.', '_', '~', '/')

/** Shorter breaks than this are usually abbreviations, as in "Mr. Blue Sky". */
private const val SHORTEST = 4

/** A title from a caption: its first meaningful phrase, without tags and emoji. Null if none. */
internal fun titleFrom(caption: String): String? = caption.lineSequence()
    .map { line ->
        val text = line.replace(NOISE, " ").replace(EMOJI, " ").replace(SPACES, " ").trim(*EDGES)
        val end = BREAK.findAll(text).firstOrNull { it.range.first >= SHORTEST }?.range?.first
        text.substring(0, end ?: text.length).trim(*EDGES)
    }
    .firstOrNull { title -> title.any { it.isLetter() } }
