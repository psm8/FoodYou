package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Stored under a fixed name, so that the classes can be renamed and moved. See ADR-0003. */
@Serializable sealed interface EatingHabitsEvent : DomainEvent

@Serializable
@SerialName("kcalibi.chosen-plan-remembered")
data class ChosenPlanRememberedEvent(val food: FoodSnapshotId.Tracked, val choice: ChosenPlan) :
    EatingHabitsEvent

@Serializable
@SerialName("kcalibi.chosen-plan-forgotten")
data class ChosenPlanForgottenEvent(val food: FoodSnapshotId.Tracked) : EatingHabitsEvent

/** [mealId] is null for the meals by time of day. */
@Serializable
@SerialName("kcalibi.other-food-meal-chosen")
data class OtherFoodMealChosenEvent(val mealId: MealId?) : EatingHabitsEvent
