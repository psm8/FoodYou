package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.uuid.Uuid
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What the photo server has to be told about the photos it keeps. Stored as JSON until it is
 * delivered, so the names must not change.
 */
@Serializable
sealed interface PhotoUpdate {
    /**
     * What the photo really shows. The food is the one in the photo, whatever was logged.
     *
     * @property diaryEntryId null when the photo did not become a diary entry.
     */
    @Serializable
    @SerialName("confirm")
    data class Confirm(
        val photoId: Uuid,
        val foodId: FoodSnapshotId.Tracked,
        val weight: Weight,
        val diaryEntryId: FoodDiaryEntryId?,
        // Confirmations stored without a purpose are of eaten food.
        val purpose: PhotoPurpose = PhotoPurpose.Eaten,
    ) : PhotoUpdate

    @Serializable
    @SerialName("delete_photos_of")
    data class DeletePhotosOf(val foodId: FoodSnapshotId.Tracked) : PhotoUpdate

    @Serializable @SerialName("delete_all") data object DeleteAll : PhotoUpdate
}

/** These waiting updates and [update]. A deletion drops the older ones it would undo. */
fun List<PhotoUpdate>.adding(update: PhotoUpdate): List<PhotoUpdate> =
    when (update) {
        is PhotoUpdate.Confirm -> this + update
        is PhotoUpdate.DeletePhotosOf ->
            filterNot { it is PhotoUpdate.Confirm && it.foodId == update.foodId } + update
        PhotoUpdate.DeleteAll -> listOf(update)
    }
