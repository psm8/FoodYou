package com.maksimowiczm.foodyou.account.domain

import kotlinx.serialization.Serializable

@Serializable
enum class HomeCard {
    Calendar,
    MealCards,
    Stash,
    Goal,
    LeftoverCheck,
    CurrentMeal;

    companion object {
        val defaultOrder = listOf(Goal, LeftoverCheck, CurrentMeal, Stash, Calendar, MealCards)
    }
}
