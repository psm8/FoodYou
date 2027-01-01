package com.maksimowiczm.foodyou.features.home.ui

import androidx.compose.runtime.*
import com.maksimowiczm.foodyou.account.domain.HomeCard
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import io.github.psm8.kcalibi.assumedeating.AssumedPortion
import io.github.psm8.kcalibi.dailygoal.DailyGoals
import io.github.psm8.kcalibi.features.stash.StashCardUiState
import io.github.psm8.kcalibi.shopreceipts.ShopProblem
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.Serializable

/**
 * @property date the selected day, which [meals] and [activeMealId] belong to.
 * @property currentMeal the meal of today that fits the time of day, whatever day is selected. Null
 *   until it is loaded.
 * @property shopProblem why receipts of the connected shop are missing.
 * @property unmatchedLines how many receipt lines wait for the user to say what they are.
 * @property addedFromReceipts the food that receipts added to the stash today.
 * @property unconfirmedReceipts how many receipts wait for the user to confirm their food.
 */
@Immutable
data class HomeUiState(
    val profiles: List<Profile> = emptyList(),
    val selectedProfileId: ProfileId? = null,
    val date: LocalDate,
    val meals: List<HomeMealState> = emptyList(),
    val activeMealId: MealId? = null,
    val currentMeal: HomeMealState.Linked? = null,
    val homeCardsOrder: List<HomeCard> = HomeCard.defaultOrder,
    val stashCard: StashCardUiState? = null,
    val dailyGoals: DailyGoals = DailyGoals(),
    val hasPhotoServer: Boolean = false,
    val shopProblem: ShopProblem? = null,
    val unmatchedLines: Int = 0,
    val addedFromReceipts: List<MeasuredFoodSnapshot> = emptyList(),
    val unconfirmedReceipts: Int = 0,
) {
    val selectedProfile = profiles.singleOrNull { it.id == selectedProfileId }
    val activeMeal =
        meals.filterIsInstance<HomeMealState.Linked>().singleOrNull { it.id == activeMealId }
}

sealed interface HomeMealState {
    val foods: List<HomeFoodState>

    @Immutable data class Unlinked(override val foods: List<HomeFoodState>) : HomeMealState

    @Immutable
    data class Linked(
        val id: MealId,
        val name: String,
        override val foods: List<HomeFoodState>,
    ) : HomeMealState
}

sealed interface HomeFoodState {
    val measuredNutritionFacts: NutritionFacts

    sealed interface Logged : HomeFoodState {
        val id: Id
        val time: LocalTime
    }

    @Serializable
    sealed interface Id {
        @Serializable data class FoodDiary(val value: FoodDiaryEntryId) : Id

        @Serializable data class QuickAdd(val value: QuickFoodDiaryEntryId) : Id
    }

    @Immutable
    data class FoodDiaryEntry(
        override val id: Id.FoodDiary,
        override val time: LocalTime,
        val snapshot: MeasuredFoodSnapshot,
    ) : Logged {
        override val measuredNutritionFacts = snapshot.measuredNutritionFacts
    }

    @Immutable
    data class QuickAdd(
        override val id: Id.QuickAdd,
        override val time: LocalTime,
        val name: String,
        override val measuredNutritionFacts: NutritionFacts,
    ) : Logged

    @Immutable
    data class Assumed(val portion: AssumedPortion) : HomeFoodState {
        override val measuredNutritionFacts = portion.food.measuredNutritionFacts
    }
}
