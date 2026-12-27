package com.maksimowiczm.foodyou.app

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.FavoriteFoodId
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.photologging.FakePhotoServer
import com.maksimowiczm.foodyou.features.photologging.InMemoryPreferences
import com.maksimowiczm.foodyou.features.photologging.PhotoReading
import com.maksimowiczm.foodyou.features.photologging.ScalePhotoViewModel
import com.maksimowiczm.foodyou.features.photologging.credentials
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.photologging.domain.PhotoServer
import com.maksimowiczm.foodyou.photologging.domain.PhotoServerCredentialsRepository
import com.maksimowiczm.foodyou.photologging.domain.RecognisedFood
import com.maksimowiczm.foodyou.photologging.domain.Recognition
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.Batch
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.UserProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductCommand
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.core.Koin
import org.koin.dsl.module

class ScalePhotoIntegrationTest {
    private val ham = product("Ham")
    private val bread = product("Bread")
    private val tomato = product("Tomato")

    @Test
    fun photo_of_ham_at_30_g_lowers_a_batch_of_100_g_to_70_g() = runTest {
        val hamId = FoodSnapshotId.UserProduct(ham.id.value)
        val server =
            FakePhotoServer(
                Ok(Recognition(RecognisedFood.Listed(hamId, isUnsure = false), 30.grams))
            )
        val fakes = module {
            single<PhotoServer> { server }
            single<DataStore<Preferences>> { InMemoryPreferences() }
        }
        runKoin(fakes) {
            setUpProfileWithTomatoAsFavorite()
            get<PhotoServerCredentialsRepository>().save(credentials(crypto = get()))
            get<StashService>()
                .addFoods(
                    snapshots = listOf(ham.weighing(100.0)),
                    stashId = null,
                    addedAt = Clock.System.now() - 1.days,
                )

            val viewModel: ScalePhotoViewModel = get()
            viewModel.openPhoto(byteArrayOf(1, 2, 3))

            val state = viewModel.uiState.first { it?.reading is PhotoReading.Done }!!
            assertEquals(listOf("Ham", "Tomato", "Bread"), server.listed.single().map { it.name })
            assertEquals(hamId, state.food?.snapshot?.id)
            assertEquals(30.0, state.amount)
            assertEquals(100.0, get<StashService>().observeBatches().first().single().gramsLeft())

            viewModel.save(isTracked = true)

            val _ =
                get<StashService>().observeBatches().first { batches ->
                    abs(batches.single().gramsLeft() - 70.0) < 0.001
                }
        }
    }

    @Test
    fun tomato_at_120_g_is_looked_up_and_listed_with_the_next_photo_once_logged() = runTest {
        val server = FakePhotoServer(Ok(Recognition(RecognisedFood.Loose("tomato"), 120.grams)))
        val fakes = module {
            single<PhotoServer> { server }
            single<DataStore<Preferences>> { InMemoryPreferences() }
        }
        runKoin(fakes) {
            setUpProfileWithTomatoAsFavorite()
            get<PhotoServerCredentialsRepository>().save(credentials(crypto = get()))

            val viewModel: ScalePhotoViewModel = get()
            viewModel.openPhoto(byteArrayOf(1, 2, 3))

            val state = viewModel.uiState.first { it?.foodToSave != null }!!
            val rawTomato = state.food!!.snapshot
            assertEquals("Tomato, raw", rawTomato.snapshot.name.english)
            assertEquals(
                120.0,
                state.measuredFood?.quantity?.absoluteQuantity?.forceWeight()?.grams,
            )
            assertTrue(state.otherLooseFoods.isNotEmpty())
            assertFalse(server.listed.single().any { it.id == rawTomato.id })

            viewModel.save(isTracked = true)
            val _ =
                get<HomeDao>().observeEntries(state.profileId.value, state.dateTime.date).first {
                    it.size == 2
                }

            val nextPhoto: ScalePhotoViewModel = get()
            nextPhoto.openPhoto(byteArrayOf(4, 5, 6))
            val _ = nextPhoto.uiState.first { it?.reading is PhotoReading.Done }

            assertEquals("Tomato, raw", server.listed.last().find { it.id == rawTomato.id }?.name)
        }
    }

    /** Bread was logged before, so it is among the foods sent as well. */
    private suspend fun Koin.setUpProfileWithTomatoAsFavorite() {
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
        val now = Clock.System.now()
        get<FoodDiaryService>()
            .handle(
                entryId,
                FoodDiaryEntryCommand.Create(
                    id = entryId,
                    profileIds = setOf(profile.id),
                    snapshot = bread.weighing(50.0),
                    mealId = meal.id,
                    entryTimestamp = now,
                ),
            )
        val today = now.toLocalDateTime(TimeZone.currentSystemDefault()).date
        val _ = get<HomeDao>().observeEntries(profile.id.value, today).first { it.isNotEmpty() }
    }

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
