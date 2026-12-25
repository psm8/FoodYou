package com.maksimowiczm.foodyou.account.domain

import kotlinx.serialization.Serializable

@Serializable
enum class HomeCard {
    Calendar,
    MealCards,
    Stash;

    companion object {
        val defaultOrder = listOf(Calendar, Stash, MealCards)
    }
}
