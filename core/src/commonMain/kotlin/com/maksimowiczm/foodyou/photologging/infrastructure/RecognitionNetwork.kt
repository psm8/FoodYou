package com.maksimowiczm.foodyou.photologging.infrastructure

import kotlin.uuid.Uuid
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable internal data class ListedFoodNetwork(val id: String, val name: String)

@Serializable
internal data class RecognitionNetwork(
    val photoId: Uuid,
    val food: FoodNetwork,
    val scale: ScaleNetwork,
    val packaging: Boolean,
)

@Serializable
internal sealed interface FoodNetwork {
    @Serializable
    @SerialName("listed")
    data class Listed(val id: String, val unsure: Boolean) : FoodNetwork

    @Serializable @SerialName("loose") data class Loose(val name: String) : FoodNetwork

    @Serializable @SerialName("packaged_product") data object PackagedProduct : FoodNetwork

    @Serializable @SerialName("unknown_meal") data object UnknownMeal : FoodNetwork
}

@Serializable
internal sealed interface ScaleNetwork {
    @Serializable @SerialName("weight") data class Weight(val grams: Double) : ScaleNetwork

    @Serializable @SerialName("unreadable") data object Unreadable : ScaleNetwork

    @Serializable @SerialName("missing") data object Missing : ScaleNetwork
}
