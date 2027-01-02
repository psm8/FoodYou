package io.github.psm8.kcalibi.photologging.domain

import com.maksimowiczm.foodyou.account.domain.FavoriteFoodId
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class ListedFoodTest {
    private val ham = FoodSnapshotId.OpenFoodFacts("1")
    private val bread = FoodSnapshotId.OpenFoodFacts("2")
    private val soup = FoodSnapshotId.UserRecipe(Uuid.random())

    @Test
    fun listedFoodIds_hamInTheStashFavoriteAndLogged_isListedOnceAndFirst() {
        val listed =
            listedFoodIds(
                stash = listOf(ham),
                favorites =
                    setOf(FavoriteFoodId.Recipe(soup.id), FavoriteFoodId.OpenFoodFacts("1")),
                recentlyLogged = listOf(bread, ham, soup),
            )

        assertEquals(listOf(ham, soup, bread), listed)
    }

    @Test
    fun listedFoodIds_untrackedCopies_countAsTheFoodTheyWereCopiedFrom() {
        val listed =
            listedFoodIds(
                stash = listOf(FoodSnapshotId.Anonymous(trackedId = ham)),
                favorites = emptySet(),
                recentlyLogged =
                    listOf(FoodSnapshotId.Anonymous(), FoodSnapshotId.Anonymous(trackedId = ham)),
            )

        assertEquals(listOf(ham), listed)
    }

    @Test
    fun listedFoodIds_30InTheStash15FavoritesAnd20Logged_dropsThe15OldestLogged() {
        val stash = List(30) { FoodSnapshotId.OpenFoodFacts("stash $it") }
        val favorites = List(15) { "favorite $it" }
        val logged = List(20) { FoodSnapshotId.OpenFoodFacts("logged $it") }

        val listed =
            listedFoodIds(
                stash = stash,
                favorites = favorites.map { FavoriteFoodId.OpenFoodFacts(it) }.toSet(),
                recentlyLogged = logged,
            )

        assertEquals(
            stash + favorites.map { FoodSnapshotId.OpenFoodFacts(it) } + logged.take(5),
            listed,
        )
    }

    @Test
    fun toListedFood_brandedFood_isNamedInEnglishWithItsBrand() {
        val food =
            TrackedLeafFoodSnapshot(
                id = ham,
                name = FoodName(english = "Ham", fallback = "Szynka"),
                brand = "Farm",
                image = null,
                nutritionFacts = NutritionFacts(),
            )

        assertEquals(ListedFood(ham, "Ham (Farm)", plainName = "Ham"), food.toListedFood())
        assertEquals(ListedFood(ham, "Ham"), food.copy(brand = " ").toListedFood())
    }
}
