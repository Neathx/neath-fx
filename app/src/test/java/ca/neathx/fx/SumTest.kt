package ca.neathx.fx

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.Locale

class SumTest {
    @Before fun locale() = Locale.setDefault(Locale.CANADA)

    private fun type(keys: String) = Sum().apply { keys.forEach { press(it) } }

    @Test fun plainNumbers() {
        assertEquals(1250.0, type("1250").value()!!, 0.0)
        assertEquals(12.5, type("12.5").value()!!, 0.0)
        assertEquals(0.5, type(".5").value()!!, 0.0)
        assertEquals("7", type("007").text)
        assertEquals("1.25", type("1.2.5").text)
        assertNull(Sum().value())
    }

    @Test fun sumsFollowOrderOfOperations() {
        assertEquals(590.0, type("350+120*2").value()!!, 1e-9)
        assertEquals(5.0, type("20-5*3").value()!!, 1e-9)
        assertEquals(-2.0, type("3-10+5").value()!!, 1e-9)
        assertEquals(2.5, type("10/2/2").value()!!, 1e-9)
        assertNull(type("5/0").value())
    }

    @Test fun unfinishedSumsUseWhatIsThere() {
        assertEquals(350.0, type("350+").value()!!, 0.0)
        assertEquals("350*", type("350+*").text)
        assertEquals("", type("+").text)
    }

    @Test fun firstDigitReplacesAStartingAmount() {
        val s = Sum().apply { set("1000", fresh = true) }
        s.press('5')
        assertEquals("5", s.text)
        s.set("1000", fresh = true)
        s.press('+')
        s.press('5')
        assertEquals(1005.0, s.value()!!, 0.0)
        s.set("1000", fresh = true)
        s.backspace()
        assertEquals("", s.text)
    }

    @Test fun display() {
        assertEquals("1,250 + 300 × 2", type("1250+300*2").display())
        assertEquals("1,000.50", type("1000.50").display())
        assertEquals("12.", type("12.").display())
        assertEquals("40.21", Sum.plain(40.2091))
        assertEquals("1000", Sum.plain(1000.0))
    }

    @Test fun money() {
        assertEquals("1,234.50", Fx.money(1234.5, "CAD"))
        assertEquals("4,512", Fx.money(4512.3, "JPY"))
        assertEquals("0.040", Fx.money(0.0402, "CAD"))
        assertEquals("20k", Fx.compact(20000.0))
        assertEquals("1M", Fx.compact(1000000.0))
        assertEquals("201", Fx.compactMoney(201.4, "CAD"))
        assertEquals("12.3k", Fx.compactMoney(12345.0, "THB"))
    }
}
