package com.maksimowiczm.foodyou.swissfoodcomposition.infrastructure.room

import androidx.room3.Embedded
import com.maksimowiczm.foodyou.common.infrastructure.room.FoodNameEntity

data class SwissFoodCompositionName(
    val id: Long,
    @Embedded(prefix = "name_") val name: FoodNameEntity,
)
