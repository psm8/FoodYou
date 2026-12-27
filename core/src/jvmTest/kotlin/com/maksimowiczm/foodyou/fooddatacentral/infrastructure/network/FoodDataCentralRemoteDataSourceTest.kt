package com.maksimowiczm.foodyou.fooddatacentral.infrastructure.network

import co.touchlab.kermit.Logger
import com.maksimowiczm.foodyou.common.infrastructure.network.TestNetworkConfig
import com.maksimowiczm.foodyou.common.infrastructure.network.UnlimitedRate
import com.maksimowiczm.foodyou.common.infrastructure.network.answeringHttpClient
import com.maksimowiczm.foodyou.fooddatacentral.domain.FoodDataCentralApiError
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

class FoodDataCentralRemoteDataSourceTest {
    @Test
    fun verify_foodDoesNotExist_acceptsTheKey() = runTest {
        verify(status = 404, answer = "")
    }

    @Test
    fun verify_invalidKey_isRefused() = runTest {
        assertFailsWith<FoodDataCentralApiError.ApiKeyInvalid> {
            verify(status = 403, answer = """{ "error": { "code": "API_KEY_INVALID" } }""")
        }
    }

    private suspend fun verify(status: Int, answer: String) =
        FoodDataCentralRemoteDataSource(
                client = answeringHttpClient(answer, requests = mutableListOf(), status),
                networkConfig = TestNetworkConfig,
                rateLimiter = UnlimitedRate,
                logger = Logger,
            )
            .verify("key")
}
