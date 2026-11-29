package grupotp.medcall.app.ui.component.suggestion

import grupotp.medcall.app.ui.component.button.pressable
import grupotp.medcall.app.ui.theme.Styles
import grupotp.medcall.common.pretriage.SpecialtySuggestion
import ojaynico.kotlin.react.json
import ojaynico.kotlin.react.native.component.Pressable
import ojaynico.kotlin.react.native.component.Text
import ojaynico.kotlin.react.native.component.View
import react.ChildrenBuilder
import react.Key
import kotlin.math.roundToInt

/** Most suggestions the patient sees; the rest of the probability is spread over many specialties. */
internal const val SHOWN_SUGGESTIONS = 3

/** Below this, a second or third suggestion is noise ("<1%") and stays out of the screen. */
internal const val MIN_SHOWN_PROBABILITY = 0.05

/** The first suggestion always, then up to two more that the model gave at least 5 %. */
internal fun visibleSuggestions(suggestions: List<SpecialtySuggestion>): List<SpecialtySuggestion> =
    suggestions.take(SHOWN_SUGGESTIONS).filterIndexed { index, it -> index == 0 || it.probability >= MIN_SHOWN_PROBABILITY }

/** "92%", or "<1%" for a probability that rounds to zero. */
internal fun percentText(probability: Double): String {
    val percent = (probability * 100).roundToInt()
    return if (percent < 1) "<1%" else "$percent%"
}

/**
 * The specialties the pre-analysis suggested, each with its probability as a number and a bar.
 * Tapping one picks it. The first carries the tag "Mais indicada".
 *
 * @param selectedId highlighted suggestion, if any.
 */
internal fun ChildrenBuilder.specialtySuggestionList(
    suggestions: List<SpecialtySuggestion>,
    selectedId: Int?,
    onPick: (SpecialtySuggestion) -> Unit,
) {
    View {
        style = Styles.suggestionList
        accessibilityRole = "radiogroup"
        visibleSuggestions(suggestions).forEachIndexed { index, suggestion ->
            val selected = suggestion.specialtyId == selectedId
            val percent = percentText(suggestion.probability)
            Pressable {
                key = Key(suggestion.specialtyId.toString())
                style = pressable(Styles.suggestionRow, if (selected) Styles.suggestionRowSelected else null)
                accessibilityRole = "radio"
                ariaChecked = selected
                accessibilityLabel = "${suggestion.name}, $percent de compatibilidade com suas respostas" +
                    if (index == 0) ", mais indicada" else ""
                onPress = { onPick(suggestion) }
                View {
                    style = Styles.suggestionTop
                    View {
                        style = Styles.suggestionNameBox
                        if (index == 0) {
                            Text {
                                style = Styles.suggestionTag
                                +"Mais indicada"
                            }
                        }
                        Text {
                            style = Styles.suggestionName
                            +suggestion.name
                        }
                    }
                    Text {
                        style = Styles.suggestionPercent
                        +percent
                    }
                }
                View {
                    style = Styles.suggestionBarTrack
                    View {
                        style = arrayOf(
                            Styles.suggestionBarFill,
                            json { width = "${(suggestion.probability * 100).coerceIn(1.0, 100.0)}%" },
                        )
                    }
                }
            }
        }
    }
}
