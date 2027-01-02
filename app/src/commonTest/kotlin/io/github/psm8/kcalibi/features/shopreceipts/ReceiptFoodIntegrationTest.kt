package io.github.psm8.kcalibi.features.shopreceipts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.FavoriteFoodId
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.app.application.AppProfileManager
import com.maksimowiczm.foodyou.app.runKoin
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.common.domain.DeleteStrategy
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.event.EventNotifier
import com.maksimowiczm.foodyou.common.event.EventStore
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryEntity
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryPayload
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.UserProductCommand
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import com.maksimowiczm.foodyou.userrecipe.application.UserRecipeService
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeCommand
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import io.github.psm8.kcalibi.features.photologging.InMemoryPreferences
import io.github.psm8.kcalibi.features.stash.addFoods
import io.github.psm8.kcalibi.shopreceipts.FoodsToSuggest
import io.github.psm8.kcalibi.shopreceipts.LineOutcome
import io.github.psm8.kcalibi.shopreceipts.ProductMatch
import io.github.psm8.kcalibi.shopreceipts.ReceiptDownloadedEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptFoodService
import io.github.psm8.kcalibi.shopreceipts.ReceiptId
import io.github.psm8.kcalibi.shopreceipts.ReceiptLineId
import io.github.psm8.kcalibi.shopreceipts.Shop
import io.github.psm8.kcalibi.stash.application.StashService
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.koin.dsl.module

class ReceiptFoodIntegrationTest {
    /** Asks nobody, because requests to Open Food Facts are off until the user allows them. */
    @Test
    fun downloaded_receipt_adds_the_own_product_with_its_barcode() = runTest {
        runKoin {
            val barcode = checkNotNull(ownYoghurt.barcode).value
            get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
            val _ = get<SearchDao>().observeCountByBarcode(barcode, emptySet()).first { it > 0 }
            val receipt =
                ReceiptDownloadedEvent(
                    ReceiptId(Shop.Biedronka, "1"),
                    """{"date": "2026-01-10T17:00:00", "total_price": 5.0, "items":
                        [{"name": "Yoghurt", "ean": "$barcode", "quantity": 2,
                        "total_price_without_discount": 5.0}]}""",
                    connectedAt = Instant.parse("2026-01-01T00:00:00Z"),
                )

            get<EventStore>().publishAll(mapOf("ShopReceipts" to listOf(receipt)))
            get<EventNotifier>().notify(receipt)

            // In real time, like the databases.
            val batch =
                withContext(Dispatchers.Default) {
                    withTimeoutOrNull(10.seconds) {
                        get<StashService>().observeBatches().first { it.isNotEmpty() }.single()
                    }
                }
            assertEquals(800.0, batch?.amountLeft?.absoluteQuantity?.forceWeight()?.grams)
            val food = get<ReceiptFoodService>().observe().first { it.lines.isNotEmpty() }
            assertIs<LineOutcome.Added>(food.lines.values.single().outcome)
        }
    }

    /** The whole flow: a known product counts at once, one is matched and one is not mine. */
    @Test
    fun matched_line_is_added_and_one_that_is_not_mine_is_taken_out() = runTest {
        runKoin {
            val barcode = checkNotNull(ownYoghurt.barcode).value
            get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
            val _ = get<SearchDao>().observeCountByBarcode(barcode, emptySet()).first { it > 0 }
            val id = ReceiptId(Shop.Biedronka, "1")
            val receipt =
                ReceiptDownloadedEvent(
                    id,
                    """{"date": "2026-01-10T17:00:00", "total_price": 10.0, "items": [
                        {"name": "Yoghurt", "ean": "$barcode", "quantity": 2,
                        "total_price_without_discount": 5.0},
                        {"name": "Rolls", "ean": "1234567", "quantity": 3,
                        "total_price_without_discount": 5.0}]}""",
                    connectedAt = Instant.parse("2026-01-01T00:00:00Z"),
                )
            val service = get<ReceiptFoodService>()
            suspend fun stashBecomes(vararg grams: Double) =
                assertNotNull(
                    withContext(Dispatchers.Default) {
                        withTimeoutOrNull(10.seconds) {
                            get<StashService>().observeBatches().first { batches ->
                                batches.map {
                                    it.amountLeft.absoluteQuantity.forceWeight().grams
                                } == grams.toList()
                            }
                        }
                    },
                    "The stash never held ${grams.toList()} g",
                )

            get<EventStore>().publishAll(mapOf("ShopReceipts" to listOf(receipt)))
            get<EventNotifier>().notify(receipt)
            val _ = stashBecomes(800.0)
            assertEquals(1, service.unmatchedLines.first())

            val rolls =
                ProductMatch.Food(
                    ownYoghurt.toSnapshot(),
                    servingQuantity = null,
                    packageQuantity = null,
                    pieceQuantity = 60.grams.toAbsoluteQuantity(),
                )
            service.match(ReceiptLineId(id, 1), rolls)
            val _ = stashBecomes(800.0, 180.0)
            assertEquals(0, service.unmatchedLines.first())

            service.markNotMine(ReceiptLineId(id, 0))
            val _ = stashBecomes(180.0)
        }
    }

    /**
     * One is an own product never used, one in the stash, two are eaten and one is a favorite. A
     * deleted recipe in the diary is left out.
     */
    @Test
    fun all_foods_of_the_user_can_be_suggested() = runTest {
        // The real preferences can be opened only once in a process.
        runKoin(module { single<DataStore<Preferences>> { InMemoryPreferences() } }) {
            val recipe =
                UserRecipe(
                    id = UserRecipeId(),
                    name = FoodName(fallback = "Dressing"),
                    note = null,
                    image = null,
                    servings = 1.0,
                    components = listOf(food(FoodSnapshotId.UserProduct(ownYoghurt.id.value))),
                )
            val profile =
                Profile(
                    name = "Me",
                    avatar = Profile.Avatar.Predefined(Profile.Avatar.Predefined.Variant.Man),
                )
            val accountService = get<AccountService>()
            accountService.handle(AccountCommand.AddProfile(profile))
            accountService.handle(
                AccountCommand.AddFavoriteFood(
                    profile.id,
                    FavoriteFoodId.Recipe(recipe.id.value),
                )
            )
            get<AppProfileManager>().setAppProfileId(profile.id)
            get<UserProductService>().handle(ownYoghurt.id, UserProductCommand.Create(ownYoghurt))
            val barcode = checkNotNull(ownYoghurt.barcode).value
            val _ = get<SearchDao>().observeCountByBarcode(barcode, emptySet()).first { it > 0 }
            val cooked = recipe.copy(id = UserRecipeId())
            val deleted = recipe.copy(id = UserRecipeId())
            val recipeService = get<UserRecipeService>()
            listOf(recipe, cooked, deleted).forEach {
                recipeService.handle(it.id, UserRecipeCommand.Create(it))
            }
            val recipeCount = get<SearchDao>().observeCountByQuery("Dressing", emptySet())
            val _ = recipeCount.first { it == 3 }
            recipeService.handle(deleted.id, UserRecipeCommand.Remove(DeleteStrategy.Unlink))
            val _ = recipeCount.first { it == 2 }
            val inStash = FoodSnapshotId.OpenFoodFacts("5900000000002")
            get<StashService>().addFoods(listOf(food(inStash)), stashId = null, Clock.System.now())
            val _ = get<StashService>().observeBatches().first { it.isNotEmpty() }
            val eaten = FoodSnapshotId.SwissFoodComposition(7)
            val eatenRecipe = FoodSnapshotId.UserRecipe(cooked.id.value)
            listOf(FoodSnapshotId.UserRecipe(deleted.id.value), eatenRecipe, eaten)
                .forEachIndexed { hour, id ->
                    val entry =
                        HomeEntryEntity(
                            entryId = Uuid.random(),
                            profileId = profile.id.value,
                            mealId = null,
                            date = LocalDate(2026, 1, 1),
                            time = LocalTime(hour, 0),
                            payload = HomeEntryPayload.FoodDiaryEntry(food(id)),
                        )
                    get<HomeDao>().replaceEntries(entry.entryId, listOf(entry))
                }

            // In real time, because loading a favorite can time out.
            val foods = withContext(Dispatchers.Default) { get<FoodsToSuggest>().load() }

            assertEquals(
                listOf(
                    FoodSnapshotId.UserProduct(ownYoghurt.id.value) to "Yoghurt, 400 g",
                    inStash to "Yoghurt",
                    eaten to "Yoghurt",
                    eatenRecipe to "Yoghurt",
                    FoodSnapshotId.UserRecipe(recipe.id.value) to "Dressing, 100 g",
                ),
                foods.map { it.id to it.name },
            )
        }
    }

    private fun food(id: FoodSnapshotId.Tracked) =
        MeasuredFoodSnapshot(
            ownYoghurt.toSnapshot().copy(id = id),
            FoodSnapshotQuantity.Weight(100.grams, null, null),
        )
}
