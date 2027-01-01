package io.github.psm8.kcalibi.photologging.infrastructure

import io.github.psm8.kcalibi.photologging.domain.SentLine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class NameSuggestionRequestNetwork(
    val lines: List<SentLine>,
    val foods: List<ListedFoodNetwork>,
)

@Serializable
internal data class NameSuggestionsNetwork(val suggestions: List<NameSuggestionNetwork>)

@Serializable
internal data class NameSuggestionNetwork(val answer: SuggestedAnswerNetwork, val unsure: Boolean)

@Serializable
internal sealed interface SuggestedAnswerNetwork {
    @Serializable @SerialName("listed") data class Listed(val id: String) : SuggestedAnswerNetwork

    @Serializable
    @SerialName("public")
    data class Public(val database: String, val id: String, val name: String) :
        SuggestedAnswerNetwork

    @Serializable
    @SerialName("name_only")
    data class NameOnly(val name: String) : SuggestedAnswerNetwork

    @Serializable @SerialName("not_food") data object NotFood : SuggestedAnswerNetwork
}
