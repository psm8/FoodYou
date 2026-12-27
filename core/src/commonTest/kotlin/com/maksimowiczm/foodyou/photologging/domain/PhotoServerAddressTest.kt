package com.maksimowiczm.foodyou.photologging.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PhotoServerAddressTest {
    @Test
    fun photoServerAddressOrNull_spacesAndSlashAtTheEnd_areRemoved() {
        assertEquals(
            "https://food.example/api",
            photoServerAddressOrNull(" https://food.example/api/ "),
        )
    }

    @Test
    fun photoServerAddressOrNull_addressWithoutEncryption_isRejected() {
        assertNull(photoServerAddressOrNull("http://food.example"))
        assertNull(photoServerAddressOrNull("food.example"))
        assertNull(photoServerAddressOrNull("https://"))
    }
}
