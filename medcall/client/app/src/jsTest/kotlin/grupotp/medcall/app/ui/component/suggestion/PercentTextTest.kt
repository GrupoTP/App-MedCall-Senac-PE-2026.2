package grupotp.medcall.app.ui.component.suggestion

import grupotp.medcall.common.pretriage.SpecialtySuggestion
import kotlin.test.Test
import kotlin.test.assertEquals

class PercentTextTest {
    @Test
    fun probabilitiesReadAsWholePercentages() {
        // Act / Assert
        assertEquals("92%", percentText(0.92))
        assertEquals("100%", percentText(1.0))
        assertEquals("1%", percentText(0.005))
        assertEquals("<1%", percentText(0.004))
        assertEquals("<1%", percentText(0.0))
    }

    @Test
    fun onlyTheFirstAndTheMeaningfulSuggestionsAreShown() {
        // Arrange
        fun s(id: Int, p: Double) = SpecialtySuggestion(id, "E$id", p)

        // Act / Assert
        assertEquals(listOf(1), visibleSuggestions(listOf(s(1, 1.0), s(2, 0.0), s(3, 0.0))).map { it.specialtyId })
        assertEquals(listOf(1, 2), visibleSuggestions(listOf(s(1, 0.7), s(2, 0.25), s(3, 0.04))).map { it.specialtyId })
        assertEquals(listOf(1, 2, 3), visibleSuggestions(listOf(s(1, 0.5), s(2, 0.3), s(3, 0.1), s(4, 0.1))).map { it.specialtyId })
        assertEquals(emptyList(), visibleSuggestions(emptyList()))
    }
}
