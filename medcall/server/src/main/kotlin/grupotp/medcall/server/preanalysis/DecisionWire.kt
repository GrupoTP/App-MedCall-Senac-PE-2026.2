package grupotp.medcall.server.preanalysis

import kotlinx.serialization.Serializable

/*
 * Body of the LiteLLM decisions route (`POST /v1/decisions`), which forwards to the Jev model of
 * TypeSafe AI. Jev is a "System One" model: it does not write text, it answers typed questions
 * about a state with a probability for every option.
 *
 * LiteLLM's format, checked against the proxy on 29/11/2026: `input` is the state, `questions` is
 * a list and each choice is `{value, description}`. Answers come back in the same order, with
 * `probabilities` as `{value, probability}`.
 */

@Serializable
data class DecisionRequest(
    val model: String,
    val input: String,
    val questions: List<DecisionQuestion>,
)

@Serializable
data class DecisionQuestion(
    val name: String,
    val type: String = "choice",
    val instructions: String,
    val choices: List<DecisionChoice>,
)

@Serializable
data class DecisionChoice(
    val value: String,
    val description: String,
)

@Serializable
data class DecisionResponse(
    val model: String = "",
    val answers: List<DecisionAnswer> = emptyList(),
)

/**
 * @property type `choice`, or `refusal` when the model declined to answer; a refusal has no choice.
 */
@Serializable
data class DecisionAnswer(
    val type: String = "",
    val name: String = "",
    val choice: String? = null,
    val probabilities: List<DecisionProbability> = emptyList(),
    val confidence: Double? = null,
)

@Serializable
data class DecisionProbability(
    val value: String,
    val probability: Double,
)
