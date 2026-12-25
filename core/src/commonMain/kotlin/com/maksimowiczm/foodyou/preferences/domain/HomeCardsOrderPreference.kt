package com.maksimowiczm.foodyou.preferences.domain

import com.maksimowiczm.foodyou.account.domain.HomeCard
import kotlin.jvm.JvmInline

@JvmInline
value class HomeCardsOrderPreference(val homeCardsOrder: List<HomeCard>) : UserPreferences {
    init {
        require(homeCardsOrder.sorted() == HomeCard.entries) {
            "Home cards order must contain every card once"
        }
    }

    /** Moves [card] by [offset] places, at most to the start or the end. */
    fun move(card: HomeCard, offset: Int): HomeCardsOrderPreference {
        val index = (homeCardsOrder.indexOf(card) + offset).coerceIn(homeCardsOrder.indices)
        return HomeCardsOrderPreference(
            (homeCardsOrder - card).toMutableList().apply { add(index, card) }
        )
    }
}
