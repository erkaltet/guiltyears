package id.guiltyears.data.lyrics

import id.guiltyears.data.sources.TrackMatcher

/**
 * On-device kana→romaji for Japanese lyrics: instant, offline, no dictionary.
 *
 * Reuses [TrackMatcher.romajiOf]'s Hepburn table (dakuten, yōon, sokuon,
 * chōonpu, syllabic n) rather than carrying a second copy. Kanji has no
 * algorithmic reading, so kanji passes through untouched — this never fakes
 * furigana. That limit is why [usableLocally] gates on kana coverage: a
 * kanji-heavy sheet still goes to the network romanizer, which can read the
 * kanji; a kana-heavy sheet is answered here, for free, even offline.
 */
object KanaRomaji {

    private fun Char.isKana(): Boolean =
        this in '\u3041'..'\u3096' || this in '\u30A1'..'\u30FA'

    private fun Char.isKanji(): Boolean =
        this in '\u4E00'..'\u9FFF' || this in '\u3400'..'\u4DBF'

    fun hasKana(text: String): Boolean = text.any { it.isKana() }

    /**
     * Whether local conversion would actually read as romaji: some kana, and
     * kana at least half of the Japanese script present. Below that the
     * result is mostly untouched kanji with romaji islands — worse than the
     * network romanizer's full reading.
     */
    fun usableLocally(lines: List<LyricLine>): Boolean {
        var kana = 0
        var kanji = 0
        for (line in lines) {
            for (char in line.text) {
                when {
                    char.isKana() -> kana++
                    char.isKanji() -> kanji++
                }
            }
            line.background?.let { background ->
                for (char in background.text) {
                    when {
                        char.isKana() -> kana++
                        char.isKanji() -> kanji++
                    }
                }
            }
        }
        return kana > 0 && kana >= kanji
    }

    /** One line romanized; timing, alignment and background vocal preserved. */
    fun romanizeLine(line: LyricLine): LyricLine = line.copy(
        text = TrackMatcher.romajiOf(line.text),
        // Word spans describe the kana text, not its romaji; the sweep is
        // projected from the original via timingSource, as translations do.
        words = emptyList(),
        background = line.background?.let { romanizeLine(it) },
        timingSource = line.takeIf { it.isWordSynced },
    )

    fun romanizeLines(lines: List<LyricLine>): List<LyricLine> = lines.map(::romanizeLine)
}
