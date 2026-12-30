package io.github.psm8.kcalibi.stash.application

import com.maksimowiczm.foodyou.common.event.StreamCommand
import io.github.psm8.kcalibi.stash.domain.BatchCheck

/** @property alongside more commands, whose events are stored in the same write. */
data class BatchChecksToStore(val checks: List<BatchCheck>, val alongside: List<StreamCommand>)
