package com.maksimowiczm.foodyou.stash.domain

sealed interface StashListCommand {
    data class Create(val id: StashId, val name: String) : StashListCommand
}
