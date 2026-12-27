package com.maksimowiczm.foodyou.photologging.infrastructure

import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import io.github.vinceglb.filekit.FileKit
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.test.runTest

class FileKitScalePhotoStorageTest {
    private val files = createTempDirectory("scale-photos").toFile()
    private val storage = FileKitScalePhotoStorage()

    @BeforeTest fun setUp() = FileKit.init(appId = "test", filesDir = files, cacheDir = files)

    @AfterTest
    fun tearDown() {
        check(files.deleteRecursively())
    }

    @Test
    fun deleteAllExcept_photoLeftBehind_keepsOnlyTheOpenOne() = runTest {
        val open = FoodDiaryEntryId()
        val leftBehind = FoodDiaryEntryId()
        // No folder yet before the first photo.
        storage.deleteAllExcept(emptySet())
        storage.save(open, byteArrayOf(1))
        storage.save(leftBehind, byteArrayOf(2))

        storage.deleteAllExcept(setOf(open))

        assertContentEquals(byteArrayOf(1), storage.load(open))
        assertFalse(File(storage.resolve(leftBehind).value).exists())
    }
}
