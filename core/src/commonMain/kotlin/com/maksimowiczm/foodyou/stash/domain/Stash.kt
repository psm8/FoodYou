package com.maksimowiczm.foodyou.stash.domain

import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

@Serializable data class StashId(val value: Uuid = Uuid.random())

data class Stash(val id: StashId, val name: String)
