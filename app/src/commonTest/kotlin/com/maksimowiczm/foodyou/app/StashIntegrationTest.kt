package com.maksimowiczm.foodyou.app

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.account.domain.AccountCommand
import com.maksimowiczm.foodyou.account.domain.Profile
import com.maksimowiczm.foodyou.app.infrastructure.room.ReadModelDatabase
import com.maksimowiczm.foodyou.app.infrastructure.room.ReadModelDatabase.Companion.buildDatabase
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.capabilities.foodtoadd.FoodToAddLoader
import com.maksimowiczm.foodyou.common.domain.DeleteStrategy
import com.maksimowiczm.foodyou.common.domain.Language
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.forceWeight
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.getOrNull
import com.maksimowiczm.foodyou.features.stash.addFoods
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.application.MealPlanService
import com.maksimowiczm.foodyou.mealplan.domain.Meal
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanCommand
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.application.createDiaryEntry
import com.maksimowiczm.foodyou.stash.domain.BatchState
import com.maksimowiczm.foodyou.stash.domain.StashCorrectionReason
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.stash.domain.StashSource
import com.maksimowiczm.foodyou.stash.domain.withWeight
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.UserProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductBarcode
import com.maksimowiczm.foodyou.userproduct.domain.UserProductCommand
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import com.maksimowiczm.foodyou.userproduct.domain.toSnapshot
import com.maksimowiczm.foodyou.userrecipe.application.UserRecipeService
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipe
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeCommand
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeId
import io.github.psm8.kcalibi.assumedeating.AssumedEatingService
import io.github.psm8.kcalibi.assumedeating.ChosenPlan
import io.github.psm8.kcalibi.assumedeating.Purchase
import io.github.psm8.kcalibi.assumedeating.UsePeriod
import io.github.psm8.kcalibi.features.assumedeating.DayFoodQuery
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.databasesDir
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.path
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.core.Koin

class StashIntegrationTest {
    private val addedAt = Instant.parse("2026-01-10T12:00:00Z")

    private val bread =
        MeasuredFoodSnapshot(
            snapshot =
                TrackedLeafFoodSnapshot(
                    id = FoodSnapshotId.OpenFoodFacts("123"),
                    name = FoodName(fallback = "Bread"),
                    brand = null,
                    image = null,
                    nutritionFacts = NutritionFacts(),
                ),
            quantity =
                FoodSnapshotQuantity.Package(
                    packages = 2.0,
                    servingQuantity = null,
                    packageQuantity = 500.grams.toAbsoluteQuantity(),
                ),
        )

    @Test
    fun adding_food_without_a_stash_lists_it_in_home() = runTest {
        runKoin {
            val stashService: StashService = get()

            stashService.addFoods(snapshots = listOf(bread), stashId = null, addedAt = addedAt)

            val batch = stashService.observeBatches().first { it.isNotEmpty() }.single()
            val home = stashService.observeStashes().first().single()
            assertEquals("Home", home.name)
            assertEquals(home.id, batch.stashId)
            assertEquals(bread, batch.snapshot)
            assertEquals(addedAt, batch.addedAt)
        }
    }

    @Test
    fun adding_three_foods_at_once_lists_three_batches_in_the_chosen_stash() = runTest {
        runKoin {
            val stashService: StashService = get()
            val workId = StashId()
            stashService.handle(StashListCommand.Create(StashId(), "Home"))
            stashService.handle(StashListCommand.Create(workId, "Work"))

            stashService.addFoods(List(3) { bread }, stashId = workId, addedAt = addedAt)

            val batches = stashService.observeBatches().first { it.size == 3 }
            assertEquals(List(3) { workId }, batches.map { it.stashId })
        }
    }

    @Test
    fun own_product_is_found_by_its_whole_barcode_only() = runTest {
        runKoin {
            val productService: UserProductService = get()
            val searchDao: SearchDao = get()
            val id = UserProductId()
            val product =
                UserProduct(
                    id = id,
                    name = FoodName(fallback = "Bread"),
                    brand = null,
                    barcode = UserProductBarcode("12345678"),
                    note = null,
                    image = null,
                    nutritionFacts = NutritionFacts(),
                    servingQuantity = null,
                    packageQuantity = null,
                    isLiquid = false,
                )

            productService.handle(id, UserProductCommand.Create(product))
            val _ = searchDao.observeCountByBarcode("12345678", emptySet()).first { it > 0 }

            assertEquals(id.value, searchDao.findProductIdByBarcode("12345678"))
            assertNull(searchDao.findProductIdByBarcode("1234567"))
        }
    }

    @Test
    fun logging_food_takes_it_from_the_stash() = runTest {
        runKoin {
            addBread()

            logBread(200.0)

            waitForPackagesLeft(1.6)
        }
    }

    @Test
    fun editing_an_entry_changes_the_batch_it_used() = runTest {
        runKoin {
            addBread()
            val entryId = logBread(250.0)
            waitForPackagesLeft(1.5)

            get<FoodDiaryService>()
                .handle(
                    entryId,
                    FoodDiaryEntryCommand.Update { it.copy(snapshot = bread(100.0)) },
                )

            waitForPackagesLeft(1.8)
        }
    }

    @Test
    fun deleting_an_entry_gives_the_food_back() = runTest {
        runKoin {
            addBread()
            val entryId = logBread(250.0)
            waitForPackagesLeft(1.5)

            get<FoodDiaryService>().handle(entryId, FoodDiaryEntryCommand.Update { null })

            waitForPackagesLeft(2.0)
        }
    }

    @Test
    fun changing_the_source_gives_back_at_home_and_lowers_work() = runTest {
        runKoin {
            val stashService: StashService = get()
            val homeId = StashId()
            val workId = StashId()
            stashService.handle(StashListCommand.Create(homeId, "Home"))
            stashService.handle(StashListCommand.Create(workId, "Work"))
            stashService.addFoods(listOf(bread), homeId, addedAt)
            stashService.addFoods(listOf(bread), workId, addedAt)
            val entryId = logBread(250.0)
            waitForPackagesLeft(mapOf(homeId to 1.5, workId to 2.0))

            val entry = get<FoodDiaryService>().observe(entryId).first()!!
            stashService.changeSource(entry, saved = entry, StashSource.FromStash(workId))
            waitForPackagesLeft(mapOf(homeId to 2.0, workId to 1.5))

            get<FoodDiaryService>()
                .handle(
                    entryId,
                    FoodDiaryEntryCommand.Update { it.copy(snapshot = bread(500.0)) },
                )
            waitForPackagesLeft(mapOf(homeId to 2.0, workId to 1.0))
        }
    }

    @Test
    fun logging_a_recipe_takes_the_dish_and_leaves_the_ingredients() = runTest {
        runKoin {
            addBread()
            val dish = get<FoodToAddLoader>().load(createToast()).getOrNull()!!.snapshot
            get<StashService>().addFoods(listOf(dish), stashId = null, addedAt = addedAt)

            log(dish.copy(quantity = FoodSnapshotQuantity.Weight(300.grams, null, null)))

            // The whole recipe weighs 900 g.
            waitForLeft(dish.id to 600.0, bread.id to 1000.0)
        }
    }

    @Test
    fun recipe_without_a_dish_takes_its_ingredients_and_gives_them_back() = runTest {
        runKoin {
            addBread()
            val toast = get<FoodToAddLoader>().load(createToast()).getOrNull()!!.snapshot
            val entryId = log(toast)
            waitForLeft(bread.id to 100.0)

            get<FoodDiaryService>()
                .handle(
                    entryId,
                    FoodDiaryEntryCommand.Update {
                        it.copy(
                            snapshot =
                                toast.copy(
                                    quantity = FoodSnapshotQuantity.Weight(300.grams, null, null)
                                )
                        )
                    },
                )
            waitForLeft(bread.id to 700.0)

            get<FoodDiaryService>().handle(entryId, FoodDiaryEntryCommand.Update { null })
            waitForLeft(bread.id to 1000.0)
        }
    }

    @Test
    fun corrected_amount_is_what_is_left_and_deleting_an_entry_adds_to_it() = runTest {
        runKoin {
            val stashService: StashService = get()
            addBread()
            val entryId = logBread(250.0)
            waitForPackagesLeft(1.5)
            val batchId = stashService.observeBatches().first().single().id
            fun packages(count: Double) =
                (bread.quantity as FoodSnapshotQuantity.Package).copy(packages = count)

            stashService.correctAmount(batchId, packages(0.5), StashCorrectionReason.WrongCount)
            waitForPackagesLeft(0.5)

            get<FoodDiaryService>().handle(entryId, FoodDiaryEntryCommand.Update { null })
            waitForPackagesLeft(1.0)

            stashService.correctAmount(batchId, packages(0.0), StashCorrectionReason.ThrownAway)
            val _ = stashService.observeBatches().first { it.isEmpty() }
        }
    }

    @Test
    fun eating_from_the_newer_batch_lowers_only_that_one_and_edits_follow_it() = runTest {
        runKoin {
            addBread()
            get<StashService>().addFoods(listOf(bread), stashId = null, addedAt = addedAt + 1.days)
            val newer = get<StashService>().observeBatches().first { it.size == 2 }.last()
            val id = FoodDiaryEntryId()

            createDiaryEntry(
                command =
                    FoodDiaryEntryCommand.Create(
                        id = id,
                        profileIds = setOf(ProfileId()),
                        snapshot = bread(100.0),
                        mealId = MealId(),
                        entryTimestamp = addedAt + 2.days,
                    ),
                source = StashSource.FromBatch(newer.id),
                foodDiaryService = get(),
                stashService = get(),
            )
            waitForPackagesInEach(2.0, 1.8)

            get<FoodDiaryService>()
                .handle(id, FoodDiaryEntryCommand.Update { it.copy(snapshot = bread(250.0)) })
            waitForPackagesInEach(2.0, 1.5)

            get<FoodDiaryService>().handle(id, FoodDiaryEntryCommand.Update { null })
            waitForPackagesInEach(2.0, 2.0)
        }
    }

    @Test
    fun lowering_an_entry_after_its_batch_moved_adds_to_the_batch_in_work() = runTest {
        runKoin {
            val stashService: StashService = get()
            val workId = StashId()
            addBread()
            stashService.handle(StashListCommand.Create(workId, "Work"))
            val entryId = logBread(250.0)
            waitForPackagesLeft(1.5)

            stashService.moveBatch(stashService.observeBatches().first().single().id, workId)
            waitForPackagesLeft(mapOf(workId to 1.5))
            get<FoodDiaryService>()
                .handle(
                    entryId,
                    FoodDiaryEntryCommand.Update { it.copy(snapshot = bread(200.0)) },
                )

            waitForPackagesLeft(mapOf(workId to 1.6))
            assertEquals(addedAt, stashService.observeBatches().first().single().addedAt)
        }
    }

    @Test
    fun deleting_a_stash_removes_its_food_and_keeps_the_diary() = runTest {
        runKoin {
            val stashService: StashService = get()
            val diaryService: FoodDiaryService = get()
            addBread()
            addBread()
            val usedUpFirst = logBread(1000.0)
            waitForPackagesLeft(2.0)
            val fromOpen = logBread(250.0)
            waitForPackagesLeft(1.5)
            val homeId = stashService.observeStashes().first().single().id

            stashService.handle(StashListCommand.Delete(homeId))

            assertEquals(emptyList(), stashService.observeStashes().first())
            assertEquals(emptyList(), stashService.observeBatches().first())
            listOf(usedUpFirst, fromOpen).forEach { id ->
                val used = stashService.observeStashesFor(id).first().batches
                assertEquals(listOf(BatchState.Removed), used.map { it.state })
            }
            assertEquals(bread(1000.0), diaryService.observe(usedUpFirst).first()?.snapshot)
            assertEquals(bread(250.0), diaryService.observe(fromOpen).first()?.snapshot)
        }
    }

    @Test
    fun correcting_a_package_size_changes_the_open_batch() = runTest {
        runKoin {
            val productService: UserProductService = get()
            val product = loaf()
            val loaf = product.toMeasuredSnapshot()
            productService.handle(product.id, UserProductCommand.Create(product))
            get<StashService>().addFoods(listOf(loaf), stashId = null, addedAt = addedAt)
            val synced = log(loaf.copy(quantity = loaf.quantity.withWeight(125.grams)))
            log(loaf.copy(quantity = loaf.quantity.withWeight(125.grams)).anonymize())
            waitForLeft(loaf.id to 250.0)

            productService.handle(
                product.id,
                UserProductCommand.Update {
                    it.copy(
                        name = FoodName(fallback = "Rye loaf"),
                        packageQuantity = 400.grams.toAbsoluteQuantity(),
                    )
                },
            )

            waitForLeft(loaf.id to 200.0)
            val _ =
                get<FoodDiaryService>().observe(synced).first {
                    it?.snapshot?.quantity?.absoluteQuantity == 100.grams.toAbsoluteQuantity()
                }
            val batch = get<StashService>().observeBatches().first().single()
            assertEquals(FoodName(fallback = "Rye loaf"), batch.snapshot.name)
        }
    }

    @Test
    fun deleting_a_product_removes_its_batches_and_keeps_the_diary_entry() = runTest {
        runKoin {
            val productService: UserProductService = get()
            val stashService: StashService = get()
            val diaryService: FoodDiaryService = get()
            val product = loaf()
            val loaf = product.toMeasuredSnapshot()
            productService.handle(product.id, UserProductCommand.Create(product))
            stashService.addFoods(listOf(loaf, bread), stashId = null, addedAt = addedAt)
            val food = loaf.copy(quantity = loaf.quantity.withWeight(125.grams)).anonymize()
            val entryId = log(food)
            waitForLeft(loaf.id to 375.0, bread.id to 1000.0)
            val foodId = FoodSnapshotId.UserProduct(product.id.value)
            assertEquals(true, stashService.observeHasFood(foodId).first())

            productService.handle(product.id, UserProductCommand.Remove(DeleteStrategy.Delete))

            waitForLeft(bread.id to 1000.0)
            assertEquals(false, stashService.observeHasFood(foodId).first())
            val used = stashService.observeStashesFor(entryId).first().batches
            assertEquals(
                listOf(BatchState.Removed),
                used.filter { entryId in it.taken }.map { it.state },
            )
            assertEquals(food, diaryService.observe(entryId).first()?.snapshot)
        }
    }

    private fun loaf() =
        UserProduct(
            id = UserProductId(),
            name = FoodName(fallback = "Loaf"),
            brand = null,
            barcode = null,
            note = null,
            image = null,
            nutritionFacts = NutritionFacts(),
            servingQuantity = null,
            packageQuantity = 500.grams.toAbsoluteQuantity(),
            isLiquid = false,
        )

    /** One package. */
    private fun UserProduct.toMeasuredSnapshot() =
        MeasuredFoodSnapshot(
            toSnapshot(),
            FoodSnapshotQuantity.Package(1.0, servingQuantity, checkNotNull(packageQuantity)),
        )

    /** Oldest batch first. */
    private suspend fun Koin.waitForPackagesInEach(vararg packages: Double) {
        val expected = packages.map { PackageQuantity(it) }
        val _ =
            get<StashService>().observeBatches().first { batches ->
                batches.map { it.amountLeft.toQuantity() } == expected
            }
    }

    /** Three servings of 300 g, all bread. */
    private suspend fun Koin.createToast(): FoodSnapshotId.UserRecipe {
        val id = UserRecipeId()
        get<UserRecipeService>()
            .handle(
                id,
                UserRecipeCommand.Create(
                    UserRecipe(
                        id = id,
                        name = FoodName(fallback = "Toast"),
                        note = null,
                        image = null,
                        servings = 3.0,
                        components = listOf(bread(900.0)),
                    )
                ),
            )
        return FoodSnapshotId.UserRecipe(id.value)
    }

    private suspend fun Koin.waitForLeft(vararg grams: Pair<FoodSnapshotId, Double>) {
        val _ =
            get<StashService>().observeBatches().first { batches ->
                val left = batches.associate {
                    it.snapshot.id to it.amountLeft.absoluteQuantity.forceWeight().grams
                }
                left.keys == grams.toMap().keys &&
                    grams.all { (id, amount) -> abs(left.getValue(id) - amount) < 0.001 }
            }
    }

    private suspend fun Koin.waitForPackagesLeft(packages: Map<StashId, Double>) {
        val expected = packages.mapValues { PackageQuantity(it.value) }
        val _ =
            get<StashService>().observeBatches().first { batches ->
                batches.associate { it.stashId to it.amountLeft.toQuantity() } == expected
            }
    }

    private suspend fun Koin.addBread() =
        get<StashService>().addFoods(snapshots = listOf(bread), stashId = null, addedAt = addedAt)

    private suspend fun Koin.logBread(grams: Double): FoodDiaryEntryId = log(bread(grams))

    private suspend fun Koin.log(food: MeasuredFoodSnapshot): FoodDiaryEntryId {
        val id = FoodDiaryEntryId()
        get<FoodDiaryService>()
            .handle(
                id,
                FoodDiaryEntryCommand.Create(
                    id = id,
                    profileIds = setOf(ProfileId()),
                    snapshot = food,
                    mealId = MealId(),
                    entryTimestamp = addedAt,
                ),
            )
        return id
    }

    private fun bread(grams: Double) =
        bread.copy(quantity = FoodSnapshotQuantity.Weight(grams.grams, null, null))

    private suspend fun Koin.waitForPackagesLeft(packages: Double) {
        val _ =
            get<StashService>().observeBatches().first { batches ->
                batches.singleOrNull()?.amountLeft?.toQuantity() == PackageQuantity(packages)
            }
    }

    @Test
    fun food_added_to_a_stash_is_assumed_until_it_is_logged() = runTest {
        runKoin {
            val profile =
                Profile(name = "Me", avatar = Profile.Avatar.Predefined.Variant.Person.toAvatar())
            val meal = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
            get<AccountService>().handle(AccountCommand.AddProfile(profile))
            get<MealPlanService>()
                .handle(MealPlanCommand.Initialize(Language.English, listOf(meal)))
            val date = addedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date
            val dayFood = get<DayFoodQuery>().observe(profile.id, date)
            suspend fun waitForAssumed(packages: Double) = dayFood.first { day ->
                day.assumed.map { it.food.quantity.toQuantity() } ==
                    listOf(PackageQuantity(packages))
            }

            get<AssumedEatingService>()
                .addFoods(
                    listOf(Purchase(bread, lastChoice = ChosenPlan())),
                    stashId = null,
                    addedAt = addedAt,
                )
            assertEquals(meal.id, waitForAssumed(2.0).assumed.single().mealId)

            val _ = logBread(250.0)
            val _ = waitForAssumed(1.5)

            val batch = get<StashService>().observeBatches().first().single()
            get<AssumedEatingService>()
                .changeUsePlan(batch.id, ChosenPlan(UsePeriod.Days(2)), addedAt)
            val _ = waitForAssumed(0.75)
        }
    }

    @Test
    fun food_assumed_8_days_ago_becomes_a_diary_entry_of_that_day() = runTest {
        runKoin {
            val profile =
                Profile(name = "Me", avatar = Profile.Avatar.Predefined.Variant.Person.toAvatar())
            val meal = Meal(name = "Snacks", timeWindow = Meal.TimeWindow.AllDay)
            get<AccountService>().handle(AccountCommand.AddProfile(profile))
            get<MealPlanService>()
                .handle(MealPlanCommand.Initialize(Language.English, listOf(meal)))
            get<AssumedEatingService>()
                .addFoods(
                    listOf(Purchase(bread, lastChoice = ChosenPlan())),
                    stashId = null,
                    addedAt = addedAt,
                )

            get<AssumedEatingService>().logSettledDays(addedAt + 8.days)

            val date = addedAt.toLocalDateTime(TimeZone.currentSystemDefault()).date
            val day = get<DayFoodQuery>().observe(profile.id, date).first { it.logged.isNotEmpty() }
            assertEquals(meal.id.value, day.logged.single().mealId)
            assertEquals(emptyList(), day.assumed)
            assertEquals(emptyList(), get<StashService>().observeBatches().first())
        }
    }

    @Test
    fun read_model_from_before_stashes_is_migrated() = runTest {
        runKoin {
            val path = (FileKit.databasesDir / "Migration.db").path
            fun open() =
                Room.databaseBuilder<ReadModelDatabase>(path)
                    .setDriver(BundledSQLiteDriver())
                    .buildDatabase()

            // Version 1 is the current schema without the stash tables.
            val created = open()
            val _ = created.batchDao.observeOpen().first()
            created.close()
            val connection = BundledSQLiteDriver().open(path)
            connection.execSQL("DROP TABLE StashBatch")
            connection.execSQL("DROP TABLE StashBatchTaken")
            connection.execSQL("PRAGMA user_version = 1")
            connection.close()

            val migrated = open()
            assertEquals(emptyList(), migrated.batchDao.observeOpen().first())
            migrated.close()
        }
    }
}
