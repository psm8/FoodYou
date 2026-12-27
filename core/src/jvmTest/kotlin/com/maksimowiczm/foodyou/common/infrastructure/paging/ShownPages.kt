package com.maksimowiczm.foodyou.common.infrastructure.paging

import androidx.paging.CombinedLoadStates
import androidx.paging.PagingData
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** What a list on the screen has of a paged search: its items and its load states. */
class ShownPages<T : Any> : PagingDataPresenter<T>(mainContext = EmptyCoroutineContext) {
    override suspend fun presentPagingDataEvent(event: PagingDataEvent<T>) = Unit

    suspend fun show(pages: Flow<PagingData<T>>) = pages.collectLatest(::collectFrom)

    suspend fun awaitStates(isExpected: (CombinedLoadStates) -> Boolean): CombinedLoadStates =
        loadStateFlow.filterNotNull().first(isExpected)
}
