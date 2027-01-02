package io.github.psm8.kcalibi.photologging.domain

import com.maksimowiczm.foodyou.account.domain.FavoriteFoodId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.TrackedFoodSnapshot
import io.github.psm8.kcalibi.stash.domain.food

/**
 * A food sent with a scale photo or receipt lines, which the photo server can answer with.
 *
 * @property plainName without the brand and pack size, to search for.
 */
data class ListedFood(
    val id: FoodSnapshotId.Tracked,
    val name: String,
    val plainName: String = name,
)

fun TrackedFoodSnapshot.toListedFood(): ListedFood {
    val name = name.english ?: name.fallback
    return ListedFood(id, if (brand.isNullOrBlank()) name else "$name ($brand)", plainName = name)
}

private const val MAX_LISTED_FOODS = 50

/** The foods to send with a scale photo, likeliest first. */
fun listedFoodIds(
    stash: List<FoodSnapshotId>,
    favorites: Set<FavoriteFoodId>,
    recentlyLogged: List<FoodSnapshotId>,
): List<FoodSnapshotId.Tracked> =
    (stash + favorites.map { it.toFoodSnapshotId() } + recentlyLogged)
        .map { it.food }
        .filterIsInstance<FoodSnapshotId.Tracked>()
        .distinct()
        .take(MAX_LISTED_FOODS)

fun FavoriteFoodId.toFoodSnapshotId(): FoodSnapshotId.Tracked =
    when (this) {
        is FavoriteFoodId.FoodDataCentral -> FoodSnapshotId.FoodDataCentral(fdcId)
        is FavoriteFoodId.OpenFoodFacts -> FoodSnapshotId.OpenFoodFacts(barcode)
        is FavoriteFoodId.UserProduct -> FoodSnapshotId.UserProduct(id)
        is FavoriteFoodId.Recipe -> FoodSnapshotId.UserRecipe(id)
        is FavoriteFoodId.SwissFoodComposition -> FoodSnapshotId.SwissFoodComposition(id)
    }
