package com.maksimowiczm.foodyou.app.infrastructure.room

import androidx.room3.*
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchDao
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchEntity
import com.maksimowiczm.foodyou.capabilities.foodbrowsing.userfood.SearchEntityFts
import com.maksimowiczm.foodyou.common.infrastructure.room.DateConverters
import com.maksimowiczm.foodyou.common.infrastructure.room.FoodSnapshotConverter
import com.maksimowiczm.foodyou.common.infrastructure.room.FoodSnapshotIdConverter
import com.maksimowiczm.foodyou.common.infrastructure.room.QuantityTypeConverter
import com.maksimowiczm.foodyou.common.infrastructure.room.UuidConverter
import com.maksimowiczm.foodyou.features.home.integration.HomeDao
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryEntity
import com.maksimowiczm.foodyou.features.home.integration.HomeEntryPayloadConverter
import com.maksimowiczm.foodyou.fooddiary.infrastructure.room.FoodDiaryDatabase
import com.maksimowiczm.foodyou.fooddiary.infrastructure.room.FoodDiaryEntryMealEntity
import com.maksimowiczm.foodyou.fooddiary.infrastructure.room.FoodDiaryEntryReferenceEntity
import com.maksimowiczm.foodyou.fooddiary.infrastructure.room.QuickFoodDiaryEntryMealEntity
import com.maksimowiczm.foodyou.stash.infrastructure.room.BatchEntity
import com.maksimowiczm.foodyou.stash.infrastructure.room.BatchTakenEntity
import com.maksimowiczm.foodyou.stash.infrastructure.room.StashDatabase
import com.maksimowiczm.foodyou.userrecipe.infrastructure.room.UserRecipeCompositionReferenceEntity
import com.maksimowiczm.foodyou.userrecipe.infrastructure.room.UserRecipeDatabase
import com.maksimowiczm.foodyou.userrecipe.infrastructure.room.UserRecipeFlattenedCompositionView

@Database(
    entities =
        [
            SearchEntityFts::class,
            SearchEntity::class,
            UserRecipeCompositionReferenceEntity::class,
            FoodDiaryEntryReferenceEntity::class,
            FoodDiaryEntryMealEntity::class,
            QuickFoodDiaryEntryMealEntity::class,
            HomeEntryEntity::class,
            BatchEntity::class,
            BatchTakenEntity::class,
        ],
    views = [UserRecipeFlattenedCompositionView::class],
    version = ReadModelDatabase.VERSION,
    exportSchema = false,
)
@ColumnTypeConverters(
    UuidConverter::class,
    QuantityTypeConverter::class,
    FoodSnapshotIdConverter::class,
    DateConverters::class,
    FoodSnapshotConverter::class,
    HomeEntryPayloadConverter::class,
)
@ConstructedBy(ReadModelDatabaseConstructor::class)
internal abstract class ReadModelDatabase :
    RoomDatabase(), UserRecipeDatabase, FoodDiaryDatabase, StashDatabase {
    abstract val homeDao: HomeDao
    abstract val searchDao: SearchDao

    companion object {
        const val VERSION = 2

        private val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override suspend fun migrate(connection: SQLiteConnection) {
                    connection.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `StashBatch` (
                            `batchId` TEXT NOT NULL,
                            `stashId` TEXT NOT NULL,
                            `foodId` TEXT,
                            `snapshot` TEXT NOT NULL,
                            `addedAtEpochMs` INTEGER NOT NULL,
                            `start_packages` REAL NOT NULL,
                            `start_servings` REAL NOT NULL,
                            `start_grams` REAL NOT NULL,
                            `state` TEXT NOT NULL,
                            PRIMARY KEY(`batchId`)
                        )
                        """
                    )
                    connection.execSQL(
                        """
                        CREATE INDEX IF NOT EXISTS `index_StashBatch_foodId`
                        ON `StashBatch` (`foodId`)
                        """
                    )
                    connection.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `StashBatchTaken` (
                            `batchId` TEXT NOT NULL,
                            `diaryEntryId` TEXT NOT NULL,
                            `taken_packages` REAL NOT NULL,
                            `taken_servings` REAL NOT NULL,
                            `taken_grams` REAL NOT NULL,
                            `entryTimestamp` TEXT NOT NULL,
                            PRIMARY KEY(`batchId`, `diaryEntryId`)
                        )
                        """
                    )
                }
            }

        fun Builder<ReadModelDatabase>.buildDatabase(): ReadModelDatabase =
            addMigrations(MIGRATION_1_2).build()
    }
}

@Suppress("KotlinNoActualForExpect")
internal expect object ReadModelDatabaseConstructor : RoomDatabaseConstructor<ReadModelDatabase> {
    override fun initialize(): ReadModelDatabase
}
