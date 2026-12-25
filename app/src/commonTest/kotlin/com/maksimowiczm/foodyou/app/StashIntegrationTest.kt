package com.maksimowiczm.foodyou.app

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.maksimowiczm.foodyou.app.infrastructure.room.ReadModelDatabase
import com.maksimowiczm.foodyou.app.infrastructure.room.ReadModelDatabase.Companion.buildDatabase
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.common.domain.food.FoodName
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotQuantity
import com.maksimowiczm.foodyou.common.domain.food.MeasuredFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.NutritionFacts
import com.maksimowiczm.foodyou.common.domain.food.TrackedLeafFoodSnapshot
import com.maksimowiczm.foodyou.common.domain.food.toAbsoluteQuantity
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.stash.application.StashService
import com.maksimowiczm.foodyou.stash.domain.StashId
import com.maksimowiczm.foodyou.stash.domain.StashListCommand
import com.maksimowiczm.foodyou.userproduct.application.UserProductService
import com.maksimowiczm.foodyou.userproduct.domain.UserProduct
import com.maksimowiczm.foodyou.userproduct.domain.UserProductBarcode
import com.maksimowiczm.foodyou.userproduct.domain.UserProductCommand
import com.maksimowiczm.foodyou.userproduct.domain.UserProductId
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.databasesDir
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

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
    fun read_model_from_before_stashes_is_migrated() = runTest {
        runKoin {
            val path = (FileKit.databasesDir / "Migration.db").path
            fun open() =
                Room.databaseBuilder<ReadModelDatabase>(path)
                    .setDriver(BundledSQLiteDriver())
                    .buildDatabase()

            // Version 1 is the current schema without the stash table.
            val created = open()
            val _ = created.batchDao.observeAll().first()
            created.close()
            val connection = BundledSQLiteDriver().open(path)
            connection.execSQL("DROP TABLE StashBatch")
            connection.execSQL("PRAGMA user_version = 1")
            connection.close()

            val migrated = open()
            assertEquals(emptyList(), migrated.batchDao.observeAll().first())
            migrated.close()
        }
    }
}
