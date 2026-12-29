package com.maksimowiczm.foodyou.account.domain

import kotlinx.serialization.Serializable

@Serializable
enum class HomeCard {
    Calendar,
    MealCards,
    Stash,
    Goal,
    CurrentMeal;

    companion object {
        val defaultOrder = listOf(Goal, CurrentMeal, Stash, Calendar, MealCards)
    }
}
