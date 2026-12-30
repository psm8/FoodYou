package io.github.psm8.kcalibi.packaging

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.event.DomainEvent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable
sealed interface PackagingWeightEvent : DomainEvent {
    val food: FoodSnapshotId.Tracked
}

@Serializable
@SerialName("kcalibi.packaging-weight-set")
data class PackagingWeightSetEvent(override val food: FoodSnapshotId.Tracked, val grams: Double) :
    PackagingWeightEvent

@Serializable
@SerialName("kcalibi.packaging-weight-removed")
data class PackagingWeightRemovedEvent(override val food: FoodSnapshotId.Tracked) :
    PackagingWeightEvent
