package io.github.psm8.kcalibi.photologging.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What the photo server thinks an unmatched receipt line is. Stored under fixed names. See
 * ADR-0003.
 */
@Serializable
sealed interface NameSuggestion {
    /** Whether another answer can fit too. */
    val isUnsure: Boolean

    /** @property name to search for when the food cannot be loaded. */
    @Serializable
    @SerialName("food")
    data class Food(
        val id: FoodSnapshotId.Tracked,
        val name: String,
        override val isUnsure: Boolean,
    ) : NameSuggestion

    /** No food that the server knows fits, but it could write out the name. */
    @Serializable
    @SerialName("name-only")
    data class NameOnly(val name: String, override val isUnsure: Boolean) : NameSuggestion

    @Serializable
    @SerialName("not-food")
    data class NotFood(override val isUnsure: Boolean) : NameSuggestion
}
