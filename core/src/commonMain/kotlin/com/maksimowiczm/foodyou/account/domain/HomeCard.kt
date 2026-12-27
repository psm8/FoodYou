package com.maksimowiczm.foodyou.account.domain

import kotlinx.serialization.Serializable

@Serializable
enum class HomeCard {
    Calendar,
    MealCards,
    Stash,
    Goal;

    companion object {
        val defaultOrder = listOf(Goal, Stash, Calendar, MealCards)
    }
}
