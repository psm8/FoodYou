package com.maksimowiczm.foodyou.fooddiary.application

import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryAnonymizedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryDeletedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryImportedFoodYou3Event
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealLinkedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryMealUnlinkedEntryEvent
import com.maksimowiczm.foodyou.mealplan.domain.MealDeletedEvent

/**
 * Keeps the links between entries and meals.
 *
 * Deleted meals are handled here too: separate handlers run concurrently, so another one could look
 * for the entries of a meal before their links are written.
 */
class FoodDiaryMealSynchronizer(
    private val repository: FoodDiaryEntryMealRepository,
    private val foodDiaryService: FoodDiaryService,
) : EventHandler<DomainEvent> {
    override suspend fun handle(event: DomainEvent) {
        when (event) {
            is FoodDiaryEntryCreatedEntryEvent ->
                repository.saveReference(event.diaryEntryId, event.mealId)

            is FoodDiaryEntryMealLinkedEntryEvent ->
                repository.saveReference(event.diaryEntryId, event.mealId)

            is FoodDiaryEntryImportedFoodYou3Event ->
                if (event.mealId != null) {
                    repository.saveReference(event.diaryEntryId, event.mealId)
                }

            is FoodDiaryEntryMealUnlinkedEntryEvent ->
                repository.removeReference(event.diaryEntryId)

            is FoodDiaryEntryAnonymizedEntryEvent -> repository.removeReference(event.diaryEntryId)

            is FoodDiaryEntryDeletedEntryEvent -> repository.removeReference(event.diaryEntryId)

            is MealDeletedEvent -> foodDiaryService.unlinkEntriesFromMeal(event.mealId)

            else -> Unit
        }
    }
}
