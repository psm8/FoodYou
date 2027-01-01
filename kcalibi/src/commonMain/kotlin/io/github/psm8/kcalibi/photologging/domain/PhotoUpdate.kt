package io.github.psm8.kcalibi.photologging.domain

import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What the photo server has to be told about the photos it keeps and what receipt lines are. Stored
 * as JSON until it is delivered, so the names must not change.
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
        val purpose: PhotoPurpose,
    ) : PhotoUpdate

    @Serializable
    @SerialName("delete_photos_of")
    data class DeletePhotosOf(val foodId: FoodSnapshotId.Tracked) : PhotoUpdate

    /** Deletes all photos. What the server knows about receipts stays. */
    @Serializable @SerialName("delete_all") data object DeleteAll : PhotoUpdate

    /** What the user said a receipt line is, and when. */
    @Serializable
    @SerialName("remember_line_match")
    data class RememberLineMatch(
        val line: SentLine,
        val answer: LineAnswer,
        val matchedAt: Instant,
    ) : PhotoUpdate {
        /** An update that is not taken is logged, and what the user bought is personal. */
        override fun toString() = "RememberLineMatch"
    }

    /** Deletes all that the server knows about receipts. The photos stay. */
    @Serializable @SerialName("delete_line_matches") data object DeleteLineMatches : PhotoUpdate

    /** Whether it deletes everything of its kind, photos or receipts. */
    val isDeletionOfAll: Boolean
        get() = this == DeleteAll || this == DeleteLineMatches

    /** Whether it has to arrive before the [later] one, which it would delete otherwise. */
    fun holdsBack(later: PhotoUpdate): Boolean =
        isDeletionOfAll && isAboutReceipts == later.isAboutReceipts

    private val isAboutReceipts: Boolean
        get() = this is RememberLineMatch || this == DeleteLineMatches
}

/** These waiting updates and [update]. A deletion drops the older ones it would undo. */
fun List<PhotoUpdate>.adding(update: PhotoUpdate): List<PhotoUpdate> =
    when (update) {
        is PhotoUpdate.Confirm,
        is PhotoUpdate.RememberLineMatch -> this + update
        is PhotoUpdate.DeletePhotosOf ->
            filterNot { it is PhotoUpdate.Confirm && it.foodId == update.foodId } + update
        PhotoUpdate.DeleteAll,
        PhotoUpdate.DeleteLineMatches -> filterNot { update.holdsBack(it) } + update
    }
