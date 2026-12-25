package com.maksimowiczm.foodyou.app

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.maksimowiczm.foodyou.app.infrastructure.room.ReadModelDatabase
import com.maksimowiczm.foodyou.app.infrastructure.room.ReadModelDatabase.Companion.buildDatabase
import com.maksimowiczm.foodyou.common.domain.ProfileId
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.PackageQuantity
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.food.toQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.application.FoodDiaryService
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryCommand
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.mealplan.domain.MealId
import com.maksimowiczm.foodyou.stash.application.StashService
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.databasesDir
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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

            stashService.addFood(snapshot = bread, stashId = null, addedAt = addedAt)

            val batch = stashService.observeBatches().first { it.isNotEmpty() }.single()
            val home = stashService.observeStashes().first().single()
            assertEquals("Home", home.name)
            assertEquals(home.id, batch.stashId)
            assertEquals(bread, batch.snapshot)
            assertEquals(addedAt, batch.addedAt)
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

    private suspend fun Koin.addBread() =
        get<StashService>().addFood(snapshot = bread, stashId = null, addedAt = addedAt)

    private suspend fun Koin.logBread(grams: Double): FoodDiaryEntryId {
        val id = FoodDiaryEntryId()
        get<FoodDiaryService>()
            .handle(
                id,
                FoodDiaryEntryCommand.Create(
                    id = id,
                    profileIds = setOf(ProfileId()),
                    snapshot = bread(grams),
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
