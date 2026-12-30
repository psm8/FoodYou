package io.github.psm8.kcalibi.assumedeating

import com.maksimowiczm.foodyou.account.application.AccountService
import com.maksimowiczm.foodyou.common.domain.ProfileId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The profile assumed food belongs to: the first one, or null while there is none. */
fun AccountService.observeAssumedFoodProfile(): Flow<ProfileId?> =
    observe().map { it?.profiles?.firstOrNull()?.id }.distinctUntilChanged()
