package com.maksimowiczm.foodyou.fooddiary.application

import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.common.event.EventHandler
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryCreatedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryDeletedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryImportedFoodYou3Event
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryMealLinkedEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryMealRepository
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryMealUnlinkedEntryEvent
import com.maksimowiczm.foodyou.mealplan.domain.MealDeletedEvent

/**
 * Keeps the links between entries and meals.
 *
 * Deleted meals are handled here too: separate handlers run concurrently, so another one could look
 * for the entries of a meal before their links are written.
 */
class QuickFoodDiaryMealSynchronizer(
    private val repository: QuickFoodDiaryEntryMealRepository,
    private val quickFoodDiaryService: QuickFoodDiaryService,
) : EventHandler<DomainEvent> {
    override suspend fun handle(event: DomainEvent) {
        when (event) {
            is QuickFoodDiaryEntryCreatedEntryEvent ->
                repository.saveReference(event.diaryEntryId, event.mealId)

            is QuickFoodDiaryEntryImportedFoodYou3Event ->
                if (event.mealId != null) {
                    repository.saveReference(event.diaryEntryId, event.mealId)
                }

            is QuickFoodDiaryEntryMealLinkedEntryEvent ->
                repository.saveReference(event.diaryEntryId, event.mealId)

            is QuickFoodDiaryEntryMealUnlinkedEntryEvent ->
                repository.removeReference(event.diaryEntryId)

            is QuickFoodDiaryEntryDeletedEntryEvent ->
                repository.removeReference(event.diaryEntryId)

            is MealDeletedEvent -> quickFoodDiaryService.unlinkEntriesFromMeal(event.mealId)

            else -> Unit
        }
    }
}
