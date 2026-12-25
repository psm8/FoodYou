package com.maksimowiczm.foodyou.features.personalization

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.account.domain.HomeCard
import com.maksimowiczm.foodyou.preferences.domain.HomeCardsOrderPreference
import com.maksimowiczm.foodyou.preferences.domain.UserPreferencesRepository
import com.maksimowiczm.foodyou.preferences.domain.observe
import com.maksimowiczm.foodyou.preferences.domain.update
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeCardsOrderViewModel(private val preferencesRepository: UserPreferencesRepository) :
    ViewModel() {
    val order =
        preferencesRepository
            .observe<HomeCardsOrderPreference>()
            .map { it.homeCardsOrder }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = emptyList(),
            )

    fun move(card: HomeCard, offset: Int) {
        viewModelScope.launch {
            preferencesRepository.update<HomeCardsOrderPreference> { it.move(card, offset) }
        }
    }
}
