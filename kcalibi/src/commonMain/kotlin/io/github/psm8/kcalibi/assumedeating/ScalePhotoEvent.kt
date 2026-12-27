package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface ScalePhotoEvent : DomainEvent

/** Stored with what the photo changed, so that saving it again changes nothing. */
@Serializable
@SerialName("kcalibi.scale-photo-saved")
data class ScalePhotoSavedEvent(val id: FoodDiaryEntryId) : ScalePhotoEvent
