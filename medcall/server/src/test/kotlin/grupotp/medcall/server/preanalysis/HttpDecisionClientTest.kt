package grupotp.medcall.server.preanalysis

import com.sun.net.httpserver.HttpServer
import grupotp.medcall.common.security.SecretString
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.net.URI
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HttpDecisionClientTest {
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    private var status = 200
    private var body = LITELLM_ANSWER
    private var delayMillis = 0L
    private var receivedAuthorization: String? = null
    private var receivedBody = ""

    init {
        server.createContext("/v1/decisions") { exchange ->
            receivedAuthorization = exchange.requestHeaders.getFirst("Authorization")
            receivedBody = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            Thread.sleep(delayMillis)
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @AfterTest
    fun stop() = server.stop(0)

    private fun client(timeout: Duration = Duration.ofSeconds(5)) = HttpDecisionClient(
        JevSettings(
            endpoint = URI.create("http://127.0.0.1:${server.address.port}/v1/decisions"),
            apiKey = SecretString("sk-test"),
            model = "typesafe/jev-1.14",
            timeout = timeout,
        ),
    )

    private val request = DecisionRequest(
        model = "typesafe/jev-1.14",
        input = "Dor no peito há 1 hora, intensidade 9 de 10",
        questions = listOf(
            DecisionQuestion("especialidade", instructions = "Qual especialidade?", choices = listOf(DecisionChoice("Cardiologia", "Coração"))),
        ),
    )

    @Test
    fun readsTheAnswerOfTheLiteLlmProxy() {
        // Act
        val response = runBlocking { client().decide(request) }

        // Assert
        assertEquals("Bearer sk-test", receivedAuthorization)
        assertTrue("\"input\":\"Dor no peito há 1 hora, intensidade 9 de 10\"" in receivedBody)
        assertTrue("\"choices\":[{\"value\":\"Cardiologia\",\"description\":\"Coração\"}]" in receivedBody)
        assertEquals("typesafe/jev-1.14-20261014", response.model)
        val area = response.answers.first { it.name == "area" }
        assertEquals("cardiologia", area.choice)
        assertEquals(0.98, area.probabilities.first { it.value == "cardiologia" }.probability)
        assertEquals(0.97, area.confidence)
    }

    @Test
    fun anHttpErrorIsAFailure() {
        // Arrange
        status = 502
        body = """{"error":{"message":"upstream"}}"""

        // Act / Assert
        assertFailsWith<DecisionFailure> { runBlocking { client().decide(request) } }
    }

    @Test
    fun anUnreadableBodyIsAFailure() {
        // Arrange
        body = "<html>proxy error</html>"

        // Act / Assert
        assertFailsWith<DecisionFailure> { runBlocking { client().decide(request) } }
    }

    @Test
    fun aSlowModelIsAFailure() {
        // Arrange
        delayMillis = 1500

        // Act / Assert
        assertFailsWith<DecisionFailure> { runBlocking { client(Duration.ofMillis(300)).decide(request) } }
    }

    private companion object {
        /** Answer of the proxy on 29/11/2026, trimmed. */
        const val LITELLM_ANSWER = """{"model":"typesafe/jev-1.14-20261014","answers":[{"type":"choice","name":"area","choice":"cardiologia","probabilities":[{"value":"cardiologia","probability":0.98},{"value":"psicologia","probability":0.0},{"value":"clinica_geral","probability":0.02}],"confidence":0.97},{"type":"choice","name":"risco","choice":"vermelho","probabilities":[{"value":"vermelho","probability":0.99},{"value":"laranja","probability":0.01}],"confidence":0.99}],"usage":{"input_tokens":479,"output_tokens":109,"total_tokens":588}}"""
    }
}
