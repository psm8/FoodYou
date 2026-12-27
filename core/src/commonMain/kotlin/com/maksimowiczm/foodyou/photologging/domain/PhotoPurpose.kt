package com.maksimowiczm.foodyou.photologging.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What the weight on a scale photo means. Stored in [PhotoUpdate], so the names must not change.
 */
@Serializable
enum class PhotoPurpose {
    @SerialName("eaten") Eaten,
    @SerialName("left") Left,
    @SerialName("thrown_away") ThrownAway,

    /** Food that was bought or cooked and is put into a stash. */
    @SerialName("new") New,
}
