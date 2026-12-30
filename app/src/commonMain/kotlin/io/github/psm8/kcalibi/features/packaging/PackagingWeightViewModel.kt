package io.github.psm8.kcalibi.features.packaging

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maksimowiczm.foodyou.common.domain.Weight
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import io.github.psm8.kcalibi.packaging.PackagingWeight
import io.github.psm8.kcalibi.packaging.PackagingWeightService
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PackagingWeightViewModel(private val packagingWeightService: PackagingWeightService) :
    ViewModel() {
    /** Null until they are loaded. */
    val packagingWeights =
        packagingWeightService
            .observe()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5.seconds),
                initialValue = null,
            )

    fun set(food: FoodSnapshotId.Tracked, weight: Weight?) {
        viewModelScope.launch { packagingWeightService.set(PackagingWeight(food, weight)) }
    }
}
