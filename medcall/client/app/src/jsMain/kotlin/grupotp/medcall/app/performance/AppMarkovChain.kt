package grupotp.medcall.app.performance

/**
 * Chain the performance analysis runs on.
 *
 * The group's model of how a patient moves between the app's screens. Each state id is the name of a screen in `AppScreen`, so the
 * monitor can tell which state each measurement belongs to. The probabilities are estimates from
 * the main flows (sign in, pre-triage, booking, checking appointments), not measured data.
 *
 * The app opens on Boas-vindas and goes straight to Início when the device remembers the session,
 * hence Welcome → Home.
 *
 * Signed-in screens also have the side menu, which reaches Início, Pré-triagem, Agendar, Minhas
 * consultas, Configurações, Privacidade and Sair (back to Boas-vindas) from anywhere. Each menu
 * item gets 0.02 of the row (except the screen already open), and the screen's own flow keeps the
 * rest, in the same proportions as before.
 *
 * The modal and `scripts/perf-adb.ps1` read the chain from here. To change it, edit [states] and
 * [transitions], keeping one state id per screen; nothing else needs to change.
 */
internal object AppMarkovChain {
    private val states = listOf(
        MarkovState("Welcome", "Boas-vindas"),
        MarkovState("Register", "Cadastro"),
        MarkovState("Login", "Login"),
        MarkovState("Home", "Início"),
        MarkovState("PreTriage", "Pré-triagem"),
        MarkovState("PreTriageSuccess", "Pré-triagem enviada"),
        MarkovState("Schedule", "Agendar consulta"),
        MarkovState("ScheduleSuccess", "Consulta agendada"),
        MarkovState("Appointments", "Minhas consultas"),
        MarkovState("Settings", "Configurações"),
        MarkovState("PrivacyPolicy", "Privacidade"),
    )

    // Rows: where the patient is. Columns: where they go next, in the order of [states].
    //                                   Wel   Reg   Log   Home  PreT  PreTS Sch   SchS  Appt  Set   Priv
    private val transitions = listOf(
        /* Welcome          */ listOf(0.00, 0.30, 0.45, 0.25, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00),
        /* Register         */ listOf(0.15, 0.00, 0.00, 0.85, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00),
        /* Login            */ listOf(0.05, 0.05, 0.00, 0.90, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00, 0.00),
        /* Home             */ listOf(0.02, 0.00, 0.00, 0.00, 0.328, 0.00, 0.24, 0.00, 0.24, 0.152, 0.02),
        /* PreTriage        */ listOf(0.02, 0.00, 0.00, 0.196, 0.00, 0.704, 0.02, 0.00, 0.02, 0.02, 0.02),
        /* PreTriageSuccess */ listOf(0.02, 0.00, 0.00, 0.278, 0.02, 0.00, 0.622, 0.00, 0.02, 0.02, 0.02),
        /* Schedule         */ listOf(0.02, 0.00, 0.00, 0.24, 0.02, 0.00, 0.00, 0.66, 0.02, 0.02, 0.02),
        /* ScheduleSuccess  */ listOf(0.02, 0.00, 0.00, 0.364, 0.02, 0.00, 0.02, 0.00, 0.536, 0.02, 0.02),
        /* Appointments     */ listOf(0.02, 0.00, 0.00, 0.724, 0.02, 0.00, 0.196, 0.00, 0.00, 0.02, 0.02),
        /* Settings         */ listOf(0.152, 0.00, 0.00, 0.636, 0.02, 0.00, 0.02, 0.00, 0.02, 0.00, 0.152),
        /* PrivacyPolicy    */ listOf(0.02, 0.00, 0.00, 0.02, 0.02, 0.00, 0.02, 0.00, 0.02, 0.90, 0.00),
    )

    val chain = MarkovChain(
        name = "Modelo do grupo: navegação do paciente entre as telas",
        states = states,
        transitions = transitions,
    )
}
