package grupotp.medcall.server.preanalysis

import kotlinx.coroutines.future.await
import kotlinx.serialization.json.Json
import org.slf4j.LoggerFactory
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/** Asks the decision model. Tests replace it with a fake. */
fun interface DecisionClient {
    /** Throws [DecisionFailure] when there is no usable answer (off, timeout, HTTP error, bad body). */
    suspend fun decide(request: DecisionRequest): DecisionResponse
}

class DecisionFailure(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * [DecisionClient] over HTTP, with the JDK client: one POST per pre-triage, no retry. A retry
 * would make the patient wait longer at the end of the pre-triage, and the pre-triage is stored
 * without the pre-analysis anyway.
 */
class HttpDecisionClient(
    private val settings: JevSettings,
    private val http: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_SECONDS))
        .build(),
) : DecisionClient {
    private val log = LoggerFactory.getLogger(HttpDecisionClient::class.java)

    override suspend fun decide(request: DecisionRequest): DecisionResponse {
        val endpoint = settings.endpoint ?: throw DecisionFailure("Pre-analysis is off (JEV_BASE_URL is blank).")
        val builder = HttpRequest.newBuilder(endpoint)
            .timeout(settings.timeout)
            .header("Content-Type", "application/json; charset=utf-8")
            .header("Accept", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.encodeToString(request), Charsets.UTF_8))
        if (!settings.apiKey.isBlank()) {
            builder.header("Authorization", "Bearer ${settings.apiKey.value}")
        }
        val response = try {
            http.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString(Charsets.UTF_8)).await()
        } catch (error: Exception) {
            throw DecisionFailure("No answer from the decision model: ${error.javaClass.simpleName}", error)
        }
        if (response.statusCode() !in 200..299) {
            // The body may echo the pre-triage (health data); only the status goes to the log.
            val hint = when (response.statusCode()) {
                400, 404 -> " Check JEV_MODEL (${settings.model}) and JEV_DECISIONS_PATH."
                401, 403 -> " Check JEV_API_KEY."
                else -> ""
            }
            log.warn("Decision model answered HTTP {}.{}", response.statusCode(), hint)
            throw DecisionFailure("Decision model answered HTTP ${response.statusCode()}.")
        }
        return try {
            json.decodeFromString<DecisionResponse>(response.body())
        } catch (error: IllegalArgumentException) {
            throw DecisionFailure("Unreadable answer from the decision model.", error)
        }
    }

    private companion object {
        const val CONNECT_TIMEOUT_SECONDS = 3L
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }
    }
}
