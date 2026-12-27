package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.FileUri
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId

/** Keeps the photos of the open photo list, each under the diary entry it can become. */
interface ScalePhotoStorage {
    suspend fun save(id: FoodDiaryEntryId, photo: ByteArray)

    suspend fun load(id: FoodDiaryEntryId): ByteArray

    fun resolve(id: FoodDiaryEntryId): FileUri

    suspend fun delete(id: FoodDiaryEntryId)

    suspend fun deleteAllExcept(ids: Set<FoodDiaryEntryId>)
}
