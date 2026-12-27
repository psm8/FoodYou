package com.maksimowiczm.foodyou.swissfoodcomposition.domain

import androidx.paging.PagingData
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import kotlinx.coroutines.flow.Flow

interface SwissFoodCompositionRepository {
    fun search(
        query: String?,
        pageSize: Int,
        languageCode: String,
    ): Flow<PagingData<SwissFoodCompositionProduct>>

    fun count(query: String?): Flow<Int>

    fun observe(id: SwissFoodCompositionProductId): Flow<SwissFoodCompositionProduct?>

    /** The names of all products. */
    suspend fun names(): Map<SwissFoodCompositionProductId, FoodName>
}
