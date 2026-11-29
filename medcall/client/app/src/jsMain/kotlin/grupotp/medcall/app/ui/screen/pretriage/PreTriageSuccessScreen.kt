package grupotp.medcall.app.ui.screen.pretriage

import grupotp.medcall.app.ui.component.alert.clinicalDisclaimer
import grupotp.medcall.app.ui.component.button.primaryButton
import grupotp.medcall.app.ui.component.button.secondaryButton
import grupotp.medcall.app.ui.component.layout.AppFooter
import grupotp.medcall.app.ui.component.suggestion.specialtySuggestionList
import grupotp.medcall.app.ui.component.suggestion.visibleSuggestions
import grupotp.medcall.app.ui.icon.largeCheckCircleIcon
import grupotp.medcall.app.ui.theme.Palette
import grupotp.medcall.app.ui.theme.Styles
import grupotp.medcall.common.pretriage.PreTriage
import ojaynico.kotlin.react.json
import ojaynico.kotlin.react.native.component.ScrollView
import ojaynico.kotlin.react.native.component.Text
import ojaynico.kotlin.react.native.component.View
import ojaynico.kotlin.react.native.safearea.useSafeAreaInsets
import react.FC
import react.Props
import react.useState

internal external interface PreTriageSuccessScreenProps : Props {
    var preTriage: PreTriage?

    /** Opens the booking on [specialtyId], or on the first step when null. */
    var onSchedule: (specialtyId: Int?) -> Unit
    var onHome: () -> Unit
}

/**
 * Shown only after the server stored the pre-triage. The next step is booking: the screen says so
 * and leads there, starting on the specialty the pre-analysis ranked first. The patient may pick
 * another suggestion or any other specialty. The risk level never reaches this screen.
 */
internal val PreTriageSuccessScreen = FC<PreTriageSuccessScreenProps> { props ->
    val insets = useSafeAreaInsets()
    val suggestions = props.preTriage?.suggestions.orEmpty()
    var chosen by useState(suggestions.firstOrNull())
    View {
        style = Styles.screen
        ScrollView {
            style = Styles.scroll
            contentContainerStyle = Styles.successScroll
            View {
                style = arrayOf(Styles.successInner, json { paddingTop = 32 + insets.top })
                View {
                    style = arrayOf(Styles.successIcon, Styles.successIconGreen)
                    largeCheckCircleIcon(Palette.CONFIRMED_TEXT)
                }
                View {
                    style = Styles.successHeading
                    Text {
                        style = Styles.successTitle
                        accessibilityRole = "header"
                        +"Pré-triagem registrada"
                    }
                    Text {
                        style = Styles.successSubtitle
                        +"Suas respostas vão junto com a consulta que você marcar agora."
                    }
                }
                View {
                    style = Styles.nextStep
                    Text {
                        style = Styles.nextStepEyebrow
                        +"Próximo passo"
                    }
                    Text {
                        style = Styles.nextStepTitle
                        accessibilityRole = "header"
                        +"Agende sua consulta"
                    }
                    val pick = chosen
                    if (pick != null) {
                        Text {
                            style = Styles.nextStepText
                            +(
                                if (visibleSuggestions(suggestions).size == 1) {
                                    "Pelas suas respostas, esta especialidade costuma atender casos parecidos."
                                } else {
                                    "Pelas suas respostas, estas especialidades costumam atender casos parecidos. Escolha uma para continuar."
                                }
                                )
                        }
                        specialtySuggestionList(suggestions, pick.specialtyId) { chosen = it }
                        Text {
                            style = Styles.suggestionCaption
                            +(
                                "Sugestão feita por inteligência artificial com base no que você contou. Não é diagnóstico, " +
                                    "e você pode escolher outra especialidade. Seu nome e seus telefones não são usados nessa análise."
                                )
                        }
                        View {
                            style = Styles.formActions
                            primaryButton("Agendar em ${pick.name} →") { props.onSchedule(pick.specialtyId) }
                            secondaryButton("Escolher outra especialidade") { props.onSchedule(null) }
                        }
                    } else {
                        Text {
                            style = Styles.nextStepText
                            +"Escolha a especialidade, o dia e o horário. A clínica recebe suas respostas junto com o agendamento."
                        }
                        View {
                            style = Styles.formActions
                            primaryButton("Continuar para o agendamento →") { props.onSchedule(null) }
                        }
                    }
                }
                clinicalDisclaimer()
                secondaryButton("Agendar depois", onPress = props.onHome)
            }
        }
        AppFooter()
    }
}
