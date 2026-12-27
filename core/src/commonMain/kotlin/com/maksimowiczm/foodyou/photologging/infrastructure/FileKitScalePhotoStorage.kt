package com.maksimowiczm.foodyou.photologging.infrastructure

import com.maksimowiczm.foodyou.common.domain.FileUri
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.maksimowiczm.foodyou.photologging.domain.ScalePhotoStorage
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.filesDir
import io.github.vinceglb.filekit.list
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.write

internal class FileKitScalePhotoStorage : ScalePhotoStorage {
    // The Android backup rules leave this folder out by its name.
    private val folder: PlatformFile
        get() = FileKit.filesDir / "scale_photos"

    override suspend fun save(id: FoodDiaryEntryId, photo: ByteArray) {
        folder.createDirectories()
        file(id).write(photo)
    }

    override suspend fun load(id: FoodDiaryEntryId): ByteArray = file(id).readBytes()

    override fun resolve(id: FoodDiaryEntryId) = FileUri(file(id).absolutePath())

    override suspend fun delete(id: FoodDiaryEntryId) = file(id).delete(mustExist = false)

    override suspend fun deleteAllExcept(ids: Set<FoodDiaryEntryId>) {
        if (!folder.exists()) return
        val kept = ids.map { file(it).name }
        folder.list().filterNot { it.name in kept }.forEach { it.delete(mustExist = false) }
    }

    private fun file(id: FoodDiaryEntryId) = folder / "${id.id}.jpg"
}
