package grupotp.medcall.common.pretriage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Risk levels of the reference classification (the five colours of the Manchester protocol, as the
 * Ministry of Health manual of 2009 uses them). The pre-analysis suggests one; the clinic decides.
 *
 * Only the clinic sees a level: no patient route ever returns one.
 *
 * @property maxWaitMinutes reference time to care of the level in the protocol.
 */
@Serializable
enum class RiskLevel(val maxWaitMinutes: Int) {
    @SerialName("red")
    Red(0),

    @SerialName("orange")
    Orange(10),

    @SerialName("yellow")
    Yellow(60),

    @SerialName("green")
    Green(120),

    @SerialName("blue")
    Blue(240),
}
