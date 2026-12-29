package io.github.psm8.kcalibi.features.dailygoal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.domain.Energy
import com.maksimowiczm.foodyou.common.domain.ProfileId
import io.github.psm8.kcalibi.dailygoal.DailyGoalService
import kotlin.time.Clock
import kotlinx.coroutines.launch

class DailyGoalViewModel(private val dailyGoalService: DailyGoalService) : ViewModel() {
    fun setGoal(profileId: ProfileId, goal: Energy) {
        viewModelScope.launch { dailyGoalService.setGoal(profileId, goal, at = Clock.System.now()) }
    }

    fun removeGoal(profileId: ProfileId) {
        viewModelScope.launch { dailyGoalService.removeGoal(profileId, at = Clock.System.now()) }
    }
}
