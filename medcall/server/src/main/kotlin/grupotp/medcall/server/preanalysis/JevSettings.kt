package grupotp.medcall.server.preanalysis

import grupotp.medcall.common.security.SecretString
import io.ktor.server.config.ApplicationConfig
import java.net.URI
import java.time.Duration

/**
 * Where the Jev decision model answers. Everything comes from `preAnalysis.*` in application.yaml,
 * that is, from the `JEV_*` environment variables, so the proxy, the model or the key change
 * without a new build.
 *
 * @property endpoint null when `JEV_BASE_URL` is blank: the pre-analysis is off.
 */
data class JevSettings(
    val endpoint: URI?,
    val apiKey: SecretString,
    val model: String,
    val timeout: Duration,
) {
    val enabled: Boolean get() = endpoint != null

    companion object {
        /** Name of Jev in the LiteLLM proxy (OpenRouter's slug), used when `JEV_MODEL` is blank. */
        const val DEFAULT_MODEL = "typesafe/jev-1.14"

        val DISABLED = JevSettings(null, SecretString(""), DEFAULT_MODEL, Duration.ofSeconds(1))

        fun from(config: ApplicationConfig): JevSettings {
            val baseUrl = config.property("preAnalysis.baseUrl").getString().trim().trimEnd('/')
            val path = config.property("preAnalysis.path").getString().trim()
            val timeoutMillis = config.property("preAnalysis.timeoutMillis").getString().trim().toLong()
            require(timeoutMillis > 0) { "preAnalysis.timeoutMillis must be positive, got $timeoutMillis." }
            val endpoint = baseUrl.takeIf { it.isNotEmpty() }?.let {
                URI.create(it + if (path.startsWith("/")) path else "/$path")
            }
            require(endpoint == null || endpoint.scheme == "https" || endpoint.scheme == "http") {
                "JEV_BASE_URL must be an http(s) URL."
            }
            return JevSettings(
                endpoint = endpoint,
                apiKey = SecretString(config.property("preAnalysis.apiKey").getString().trim()),
                model = config.property("preAnalysis.model").getString().trim().ifEmpty { DEFAULT_MODEL },
                timeout = Duration.ofMillis(timeoutMillis),
            )
        }
    }
}
