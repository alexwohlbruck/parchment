package app.parchment.lib.auth

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** `StepUpChallenge`: how the server wants a destructive action proven, a passkey or an emailed code. */
sealed interface StepUpChallenge {
    class Passkey(val optionsJson: String) : StepUpChallenge
    data object Email : StepUpChallenge

    companion object {
        fun of(answer: JsonObject): StepUpChallenge {
            val options = answer["options"]
            return if (answer["method"]?.jsonPrimitive?.contentOrNull == "passkey" && options != null) Passkey(options.toString()) else Email
        }
    }
}
