package com.maksimowiczm.foodyou.photologging.domain

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

class PhotoUpdateTest {
    @Test
    fun confirmationStoredWithoutAPurpose_isOfEatenFood() {
        val confirmation =
            PhotoUpdate.Confirm(
                Uuid.random(),
                FoodSnapshotId.OpenFoodFacts("1"),
                30.grams,
                FoodDiaryEntryId(),
                PhotoPurpose.Eaten,
            )
        val stored = Json.encodeToJsonElement(PhotoUpdate.serializer(), confirmation).jsonObject

        assertEquals(
            confirmation,
            Json.decodeFromJsonElement(PhotoUpdate.serializer(), JsonObject(stored - "purpose")),
        )
    }
}
