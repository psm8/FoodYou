package com.maksimowiczm.foodyou.stash.domain

sealed interface StashListCommand {
    data class Create(val id: StashId, val name: String) : StashListCommand

    data class Rename(val id: StashId, val name: String) : StashListCommand

    /** Moves the stash [by] places, up when negative. */
    data class ChangePriority(val id: StashId, val by: Int) : StashListCommand

    data class Delete(val id: StashId) : StashListCommand
}
