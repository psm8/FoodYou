package com.maksimowiczm.foodyou.app

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.FavoriteFoodId
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.ServingQuantity
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.photologging.FakePhotoServer
import com.maksimowiczm.foodyou.features.photologging.InMemoryPreferences
import com.maksimowiczm.foodyou.features.photologging.PhotoReading
import com.maksimowiczm.foodyou.features.photologging.ScalePhotoUiEvent
import com.maksimowiczm.foodyou.features.photologging.ScalePhotoViewModel
import com.maksimowiczm.foodyou.features.photologging.credentials
import com.maksimowiczm.foodyou.features.stash.addFoods
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.photologging.application.PhotoUpdateService
import com.maksimowiczm.foodyou.photologging.domain.PhotoPurpose
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerError
import com.maksimowiczm.foodyou.photologging.domain.PhotoUpdate
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.UserProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductCommand
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import com.maksimowiczm.foodyou.userrecipe.application.UserRecipeService
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeCommand
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.core.Koin
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module

class ScalePhotoIntegrationTest {
    private val ham = product("Ham")
    private val bread = product("Bread")
    private val tomato = product("Tomato")

    @Test
    fun bread_ham_and_tomato_confirmed_together_land_in_one_meal_and_leave_the_stash() = runTest {
        val foods = listOf(bread, ham, tomato)
        val weights = listOf(80.0, 30.0, 120.0)
        val answers =
            foods.zip(weights) { food, grams ->
                Recognition(
                    Uuid.random(),
                    RecognisedFood.Listed(food.snapshotId, isUnsure = false),
                    grams.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            }
        val server = FakePhotoServer(Err(PhotoServerError.ServerFailed))
        val fakes = module {
            single<PhotoServer> { server }
            single<DataStore<Preferences>> { InMemoryPreferences() }
        }
        runKoin(fakes) {
            val (profileId, mealId) = setUpProfileWithTomatoAsFavorite()
            get<PhotoServerCredentialsRepository>().save(credentials(crypto = get()))
            get<StashService>()
                .addFoods(
                    snapshots = foods.map { it.weighing(200.0) },
                    stashId = null,
                    addedAt = Clock.System.now() - 1.days,
                )

            val viewModel = get<ScalePhotoViewModel> { parametersOf(SavedStateHandle()) }
            answers.forEachIndexed { index, answer ->
                server.answer = Ok(answer)
                viewModel.addPhoto(byteArrayOf(1, 2, 3))
                val _ =
                    viewModel.uiState.first {
                        it?.photos?.getOrNull(index)?.reading is PhotoReading.Done
                    }
            }
            viewModel.sayAllWasEaten()

            val list = viewModel.uiState.first { it?.canSave == true }!!
            val photos = list.photos
            val day = list.dateTime.date
            assertEquals(
                setOf("Bread", "Ham", "Tomato"),
                server.listed.first().map { it.name }.toSet(),
            )
            assertEquals(foods.map { it.snapshotId }, photos.map { it.food?.snapshot?.id })
            assertEquals(weights, photos.map { it.amount })

            viewModel.save(isTracked = true)
            assertEquals(ScalePhotoUiEvent.Saved, viewModel.uiEvents.first())

            val _ = get<HomeDao>().observeEntries(profileId.value, day).first { it.size == 3 }
            photos.forEach {
                val entry = get<FoodDiaryService>().observe(it.id).first()
                assertEquals(mealId, entry?.mealId)
            }

            val batches =
                get<StashService>().observeBatches().first { batches ->
                    batches.all { it.gramsLeft() < 200.0 }
                }
            assertEquals(
                listOf(120, 170, 80),
                foods.map { food ->
                    batches.single { it.snapshot.id == food.snapshotId }.gramsLeft().roundToInt()
                },
            )

            val _ = get<PhotoUpdateService>().observeWaiting().first { it.isEmpty() }
            assertEquals<List<PhotoUpdate>>(
                photos.indices.map {
                    PhotoUpdate.Confirm(
                        photoId = answers[it].photoId,
                        foodId = foods[it].snapshotId,
                        weight = weights[it].grams,
                        diaryEntryId = photos[it].id,
                        purpose = PhotoPurpose.Eaten,
                    )
                },
                server.updates,
            )
        }
    }

    @Test
    fun photo_of_300_g_cooked_from_a_recipe_takes_one_serving_of_rice() = runTest {
        val rice = product("Rice")
        val recipe =
            UserRecipe(
                id = UserRecipeId(),
                name = FoodName(fallback = "Boiled rice"),
                note = null,
                image = null,
                servings = 4.0,
                components = listOf(rice.weighing(800.0)),
                readyWeight = 1200.grams,
            )
        val recipeId = FoodSnapshotId.UserRecipe(recipe.id.value)
        val server =
            FakePhotoServer(
                Ok(
                    Recognition(
                        Uuid.random(),
                        RecognisedFood.Listed(recipeId, isUnsure = false),
                        300.grams,
                        isWithoutScale = false,
                        hasPackaging = false,
                    )
                )
            )
        val fakes = module {
            single<PhotoServer> { server }
            single<DataStore<Preferences>> { InMemoryPreferences() }
        }
        runKoin(fakes) {
            val (profileId) = setUpProfileWithTomatoAsFavorite()
            get<PhotoServerCredentialsRepository>().save(credentials(crypto = get()))
            get<UserProductService>().handle(rice.id, UserProductCommand.Create(rice))
            get<UserRecipeService>().handle(recipe.id, UserRecipeCommand.Create(recipe))
            get<AccountService>()
                .handle(
                    AccountCommand.AddFavoriteFood(profileId, FavoriteFoodId.Recipe(recipeId.id))
                )
            get<StashService>()
                .addFoods(
                    snapshots = listOf(rice.weighing(1000.0)),
                    stashId = null,
                    addedAt = Clock.System.now() - 1.days,
                )

            val viewModel = get<ScalePhotoViewModel> { parametersOf(SavedStateHandle()) }
            viewModel.addPhoto(byteArrayOf(1, 2, 3))

            viewModel.sayAllWasEaten()

            val state = viewModel.uiState.first { it?.canSave == true }!!
            assertEquals(
                ServingQuantity(1.0),
                state.photos.single().measuredFood?.quantity?.toQuantity(),
            )

            viewModel.save(isTracked = true)

            val _ =
                get<StashService>().observeBatches().first { batches ->
                    abs(batches.single().gramsLeft() - 800.0) < 0.001
                }
        }
    }

    @Test
    fun tomato_at_120_g_is_looked_up_and_listed_with_the_next_photo_once_logged() = runTest {
        val server =
            FakePhotoServer(
                Ok(
                    Recognition(
                        Uuid.random(),
                        RecognisedFood.Loose("tomato"),
                        120.grams,
                        isWithoutScale = false,
                        hasPackaging = false,
                    )
                )
            )
        val fakes = module {
            single<PhotoServer> { server }
            single<DataStore<Preferences>> { InMemoryPreferences() }
        }
        runKoin(fakes) {
            setUpProfileWithTomatoAsFavorite()
            get<PhotoServerCredentialsRepository>().save(credentials(crypto = get()))

            val viewModel = get<ScalePhotoViewModel> { parametersOf(SavedStateHandle()) }
            viewModel.addPhoto(byteArrayOf(1, 2, 3))
            viewModel.sayAllWasEaten()

            val list = viewModel.uiState.first { it?.canSave == true }!!
            val state = list.photos.single()
            val rawTomato = state.food!!.snapshot
            assertEquals("Tomato, raw", rawTomato.snapshot.name.english)
            assertEquals(
                120.0,
                state.measuredFood?.quantity?.absoluteQuantity?.forceWeight()?.grams,
            )
            assertTrue(state.otherMatches.isNotEmpty())
            assertFalse(server.listed.single().any { it.id == rawTomato.id })

            viewModel.save(isTracked = true)
            val _ =
                get<HomeDao>().observeEntries(list.profileId.value, list.dateTime.date).first {
                    it.size == 1
                }

            val nextPhoto = get<ScalePhotoViewModel> { parametersOf(SavedStateHandle()) }
            nextPhoto.addPhoto(byteArrayOf(4, 5, 6))
            val _ = nextPhoto.uiState.first { it?.photos?.single()?.reading is PhotoReading.Done }

            assertEquals("Tomato, raw", server.listed.last().find { it.id == rawTomato.id }?.name)
        }
    }

    /** Waits until the list shows it, because saving stores what is shown. */
    private suspend fun ScalePhotoViewModel.sayAllWasEaten() {
        uiState.filterNotNull().first().photos.forEach {
            choosePurpose(it.id, PhotoPurpose.Eaten)
        }
        val _ = uiState.filterNotNull().first { list -> list.photos.all { it.isEaten } }
    }

    /**
     * Bread was logged before, so it is among the foods sent as well. That was before the stash was
     * filled, so it takes nothing from it, however late the stash hears of it.
     */
    private suspend fun Koin.setUpProfileWithTomatoAsFavorite(): Pair<ProfileId, MealId> {
        val profile =
            Profile(
                name = "Me",
                avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
            )
        val accountService: AccountService = get()
        accountService.handle(AccountCommand.AddProfile(profile))
        accountService.handle(
            AccountCommand.AddFavoriteFood(profile.id, FavoriteFoodId.UserProduct(tomato.id.value))
        )
        get<AppProfileManager>().setAppProfileId(profile.id)
        val meal = Meal(name = "Meal", timeWindow = Meal.TimeWindow.AllDay)
        get<MealPlanService>().handle(MealPlanCommand.UpdateMeals(listOf(meal)))
        listOf(ham, bread, tomato).forEach {
            get<UserProductService>().handle(it.id, UserProductCommand.Create(it))
        }

        val entryId = FoodDiaryEntryId()
        val loggedAt = Clock.System.now() - 2.days
        get<FoodDiaryService>()
            .handle(
                entryId,
                FoodDiaryEntryCommand.Create(
                    id = entryId,
                    profileIds = setOf(profile.id),
                    snapshot = bread.weighing(50.0),
                    mealId = meal.id,
                    entryTimestamp = loggedAt,
                ),
            )
        val day = loggedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date
        val _ = get<HomeDao>().observeEntries(profile.id.value, day).first { it.isNotEmpty() }
        return profile.id to meal.id
    }

    private val UserProduct.snapshotId
        get() = FoodSnapshotId.UserProduct(id.value)

    private fun Batch.gramsLeft() = amountLeft.absoluteQuantity.forceWeight().grams

    private fun UserProduct.weighing(grams: Double) =
        MeasuredFoodSnapshot(toSnapshot(), FoodSnapshotQuantity.Weight(grams.grams, null, null))

    private fun product(name: String) =
        UserProduct(
            id = UserProductId(),
            name = FoodName(fallback = name),
            brand = null,
            barcode = null,
            note = null,
            image = null,
            nutritionFacts = NutritionFacts(),
            servingQuantity = null,
            packageQuantity = null,
            isLiquid = false,
        )
}
