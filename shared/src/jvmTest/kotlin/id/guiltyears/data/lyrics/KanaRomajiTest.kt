package id.guiltyears.data.lyrics

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KanaRomajiTest {

    private fun line(text: String) = LyricLine(timeMs = 0L, text = text)

    @Test
    fun `hiragana and katakana romanize with dakuten yoon sokuon choonpu`() {
        assertEquals("gakkou", KanaRomaji.romanizeLine(line("がっこう")).text)
        assertEquals("kyou", KanaRomaji.romanizeLine(line("きょう")).text)
        assertEquals("chotto", KanaRomaji.romanizeLine(line("ちょっと")).text)
        assertEquals("koikogare", KanaRomaji.romanizeLine(line("コイコガレ")).text)
        assertEquals("doa", KanaRomaji.romanizeLine(line("ドア")).text)
        assertEquals("shimbun", KanaRomaji.romanizeLine(line("しんぶん")).text)
    }

    @Test
    fun `kanji passes through untouched, never a faked reading`() {
        assertEquals("第zero感", KanaRomaji.romanizeLine(line("第ゼロ感")).text)
    }

    @Test
    fun `latin and spacing survive`() {
        assertEquals("kimi no na wa", KanaRomaji.romanizeLine(line("きみ の な は")).text)
        // Line-final topic particle, attached to the word before it.
        assertEquals("kimi no namae wa", KanaRomaji.romanizeLine(line("きみ の なまえは")).text)
        assertEquals("hello sekai", KanaRomaji.romanizeLine(line("hello せかい")).text)
    }

    @Test
    fun `local use is gated on kana coverage`() {
        assertTrue(KanaRomaji.usableLocally(listOf(line("きみのなまえは"))))
        assertTrue(KanaRomaji.usableLocally(listOf(line("君のなまえは"))))
        // Kanji-heavy: the network romanizer reads it better.
        assertFalse(KanaRomaji.usableLocally(listOf(line("運命の糸を手繰り寄せて"))))
        // No kana at all: nothing local to do.
        assertFalse(KanaRomaji.usableLocally(listOf(line("hello world"))))
        assertFalse(KanaRomaji.usableLocally(emptyList()))
    }

    @Test
    fun `timing and background vocal are preserved`() {
        val original = LyricLine(
            timeMs = 1_000L,
            text = "きみ",
            sungUntilMs = 2_000L,
            background = LyricLine(timeMs = 1_200L, text = "ああ"),
        )
        val romanized = KanaRomaji.romanizeLine(original)
        assertEquals("kimi", romanized.text)
        assertEquals(1_000L, romanized.timeMs)
        assertEquals(2_000L, romanized.sungUntilMs)
        assertEquals("aa", romanized.background?.text)
        assertTrue(romanized.words.isEmpty())
    }
}
