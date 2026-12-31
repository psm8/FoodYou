package io.github.psm8.kcalibi.photologging.infrastructure

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryId
import com.sun.net.httpserver.HttpServer
import io.github.psm8.kcalibi.fakes.failingHttpClient
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.photologging.domain.PhotoPurpose
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentials
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate
import io.github.psm8.kcalibi.photologging.domain.RecognisedFood
import io.github.psm8.kcalibi.photologging.domain.Recognition
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.uuid.Uuid
import kotlinx.coroutines.test.runTest

class HttpPhotoServerTest {
    private val ham = ListedFood(FoodSnapshotId.OpenFoodFacts("590"), "Ham")
    private val bread = ListedFood(FoodSnapshotId.OpenFoodFacts("591"), "Bread")
    private val photo = "a photo".encodeToByteArray()

    private val photoId = Uuid.random()

    private data class Request(
        val method: String,
        val path: String,
        val query: String?,
        val authorization: String?,
        val contentType: String?,
        val body: String,
    )

    private val requests = mutableListOf<Request>()
    private var status = 200
    private var answer = ""
    private var location: String? = null
    private var breaksOffWithoutAnswer = false

    /** Stands in for the photo server on this computer. */
    private var fakeServer = startServer(port = 0)
    private val address = "http://localhost:${fakeServer.address.port}"

    private fun startServer(port: Int) =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0).apply {
            createContext("/") { exchange ->
                requests +=
                    Request(
                        method = exchange.requestMethod,
                        path = exchange.requestURI.path,
                        query = exchange.requestURI.query,
                        authorization = exchange.requestHeaders.getFirst("Authorization"),
                        contentType = exchange.requestHeaders.getFirst("Content-Type"),
                        body = exchange.requestBody.readBytes().decodeToString(),
                    )
                if (breaksOffWithoutAnswer) {
                    exchange.close()
                    return@createContext
                }
                location?.let { exchange.responseHeaders.add("Location", it) }
                val bytes = answer.encodeToByteArray()
                exchange.sendResponseHeaders(
                    status,
                    if (bytes.isEmpty()) -1 else bytes.size.toLong(),
                )
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }

    private val client = photoServerHttpClient()

    @AfterTest
    fun tearDown() {
        client.close()
        fakeServer.stop(0)
    }

    @Test
    fun recognise_hamAt30g_sendsPhotoFoodsAndKeyAndReadsTheAnswer() = runTest {
        answer =
            """
            {"photoId": "$photoId", "added": "later", "packaging": false, "scale": {"type": "weight", "grams": 30},
             "food": {"type": "listed", "id": "OPEN_FOOD_FACTS:590", "unsure": true}}
            """

        val result = recognise()

        assertEquals(
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.Listed(ham.id, isUnsure = true),
                    30.grams,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            ),
            result,
        )
        val request = requests.single()
        assertEquals("/recognitions", request.path)
        assertEquals("Bearer secret", request.authorization)
        assertContains(request.contentType!!, "multipart/form-data")
        val boundary = request.contentType.substringAfter("boundary=")
        assertEquals("--$boundary--", request.body.trimEnd().lines().last())
        val (photoPart, foodsPart) = request.body.split("name=\"foods\"").let { it[0] to it[1] }
        assertContains(photoPart, "Content-Type: image/jpeg")
        assertContains(photoPart, "a photo")
        assertContains(foodsPart, "Content-Type: application/json")
        assertContains(
            foodsPart,
            """[{"id":"OPEN_FOOD_FACTS:590","name":"Ham"},{"id":"OPEN_FOOD_FACTS:591","name":"Bread"}]""",
        )
    }

    @Test
    fun recognise_foodNotListed_saysWhatKindItIs() = runTest {
        fun inItsPack(food: RecognisedFood) =
            Recognition(photoId, food, null, isWithoutScale = false, hasPackaging = true)

        suspend fun recognised(food: String): Any {
            answer =
                """{"photoId": "$photoId", "food": $food, "scale": {"type": "unreadable"}, "packaging": true}"""
            return recognise()
        }

        assertEquals(
            Ok(inItsPack(RecognisedFood.Loose("apple"))),
            recognised("""{"type": "loose", "name": "apple"}"""),
        )
        assertEquals(
            Ok(inItsPack(RecognisedFood.UnknownPackage)),
            recognised("""{"type": "packaged_product"}"""),
        )
        assertEquals(
            Ok(inItsPack(RecognisedFood.UnknownMeal)),
            recognised("""{"type": "unknown_meal"}"""),
        )
    }

    @Test
    fun recognise_noScaleOnThePhoto_isWithoutScale() = runTest {
        answer =
            """{"photoId": "$photoId", "food": {"type": "unknown_meal"}, "scale": {"type": "missing"}, "packaging": false}"""

        assertEquals(
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.UnknownMeal,
                    null,
                    isWithoutScale = true,
                    hasPackaging = false,
                )
            ),
            recognise(),
        )
    }

    @Test
    fun recognise_scaleBelowZero_hasNoWeight() = runTest {
        answer =
            """{"photoId": "$photoId", "food": {"type": "unknown_meal"}, "scale": {"type": "weight", "grams": -12}, "packaging": false}"""

        assertEquals(
            Ok(
                Recognition(
                    photoId,
                    RecognisedFood.UnknownMeal,
                    null,
                    isWithoutScale = false,
                    hasPackaging = false,
                )
            ),
            recognise(),
        )
    }

    @Test
    fun recognise_serverRefuses_saysWhy() = runTest {
        suspend fun errorFor(refused: Int): Any {
            status = refused
            return recognise()
        }

        assertEquals(Err(PhotoServerError.WrongKey), errorFor(401))
        assertEquals(Err(PhotoServerError.DailyLimitReached), errorFor(429))
        assertEquals(Err(PhotoServerError.ServerFailed), errorFor(503))
    }

    @Test
    fun recognise_answerItCannotUse_isAFailureOfTheServer() = runTest {
        answer = "<html>Welcome</html>"
        assertEquals(Err(PhotoServerError.ServerFailed), recognise())

        answer =
            """
            {"photoId": "$photoId", "food": {"type": "listed", "id": "OPEN_FOOD_FACTS:999", "unsure": false},
             "scale": {"type": "missing"}, "packaging": false}
            """
        assertEquals(Err(PhotoServerError.ServerFailed), recognise())

        answer =
            """
            {"photoId": "no UUID", "food": {"type": "unknown_meal"},
             "scale": {"type": "missing"}, "packaging": false}
            """
        assertEquals(Err(PhotoServerError.ServerFailed), recognise())
    }

    @Test
    fun send_confirmation_saysWhatThePhotoShowsAndWhereItWasLogged() = runTest {
        status = 204
        val entryId = FoodDiaryEntryId()

        val confirmation =
            PhotoUpdate.Confirm(photoId, ham.id, 30.5.grams, entryId, PhotoPurpose.Eaten)
        assertEquals(Ok(Unit), send(confirmation))

        val request = requests.single()
        assertEquals("PUT /photos/$photoId", "${request.method} ${request.path}")
        assertEquals("Bearer secret", request.authorization)
        assertEquals("application/json", request.contentType)
        assertEquals(
            """{"foodId":"OPEN_FOOD_FACTS:590","diaryEntryId":"${entryId.id}","grams":30.5,"meaning":"eaten"}""",
            request.body,
        )
    }

    @Test
    fun send_confirmationWithoutADiaryEntry_saysWhatHappenedToTheFood() = runTest {
        status = 204

        listOf(PhotoPurpose.Left, PhotoPurpose.ThrownAway, PhotoPurpose.New).forEach {
            assertEquals(Ok(Unit), send(PhotoUpdate.Confirm(photoId, ham.id, 120.grams, null, it)))
        }

        // The server knows no new food. It was not eaten, so it is left.
        assertEquals(
            listOf("left", "thrown_away", "left").map {
                """{"foodId":"OPEN_FOOD_FACTS:590","diaryEntryId":null,"grams":120.0,"meaning":"$it"}"""
            },
            requests.map { it.body },
        )
    }

    @Test
    fun send_deletions_deleteThePhotosOfOneFoodOrAll() = runTest {
        status = 204

        assertEquals(Ok(Unit), send(PhotoUpdate.DeletePhotosOf(ham.id)))
        assertEquals(Ok(Unit), send(PhotoUpdate.DeleteAll))

        assertEquals(
            listOf("DELETE /photos/by-food foodId=OPEN_FOOD_FACTS:590", "DELETE /photos null"),
            requests.map { "${it.method} ${it.path} ${it.query}" },
        )
        assertEquals(setOf<String?>("Bearer secret"), requests.map { it.authorization }.toSet())
    }

    @Test
    fun send_answers_tellRefusedForGoodFromTryAgain() = runTest {
        suspend fun errorFor(refused: Int): Any {
            status = refused
            return send(PhotoUpdate.DeleteAll)
        }

        listOf(400, 410).forEach {
            assertEquals(Err(PhotoServerError.Refused), errorFor(it), "$it")
        }
        assertEquals(Err(PhotoServerError.WrongKey), errorFor(401))
        assertEquals(Err(PhotoServerError.DailyLimitReached), errorFor(429))
        listOf(500, 503).forEach {
            assertEquals(Err(PhotoServerError.ServerFailed), errorFor(it), "$it")
        }
    }

    @Test
    fun recognise_noAnswer_tellsNoConnectionFromASlowServer() = runTest {
        assertEquals(
            Err(PhotoServerError.NoConnection),
            recognise(failingHttpClient(IOException("offline"))),
        )
        assertEquals(
            Err(PhotoServerError.ServerFailed),
            recognise(failingHttpClient(HttpRequestTimeoutException(address, 60_000))),
        )
    }

    @Test
    fun recognise_serverClosedTheConnectionOfTheLastRequest_sendsThePhotoOverANewOne() = runTest {
        status = 204
        assertEquals(Ok(), checkKey("secret"))
        fakeServer.stop(0)
        fakeServer = startServer(fakeServer.address.port)
        status = 429

        assertEquals(Err(PhotoServerError.DailyLimitReached), recognise())
        assertContains(requests.last().body, "a photo")
    }

    /** Each photo the server reads counts for the daily limit and is sent to the AI provider. */
    @Test
    fun recognise_connectionBreaksOffAfterThePhoto_doesNotSendItAgain() = runTest {
        status = 204
        assertEquals(Ok(), checkKey("secret"))
        breaksOffWithoutAnswer = true

        assertEquals(Err(PhotoServerError.NoConnection), recognise())
        assertEquals(listOf("/key", "/recognitions"), requests.map { it.path })
    }

    @Test
    fun checkKey_answers_onlyNoContentMeansTheKeyIsRight() = runTest {
        status = 204
        assertEquals(Ok(Unit), checkKey("secret"))
        assertEquals(
            "/key" to "Bearer secret",
            requests.single().let { it.path to it.authorization },
        )

        status = 401
        assertEquals(Err(PhotoServerError.WrongKey), checkKey("secret"))

        status = 200
        assertEquals(Err(PhotoServerError.ServerFailed), checkKey("secret"))
    }

    @Test
    fun checkKey_redirect_doesNotSendTheKeyThere() = runTest {
        status = 302
        location = "$address/elsewhere"

        assertEquals(Err(PhotoServerError.ServerFailed), checkKey("secret"))
        assertEquals(listOf("/key"), requests.map { it.path })
    }

    @Test
    fun checkKey_keyThatNoHeaderCanHold_isWrongAndNotSent() = runTest {
        assertEquals(Err(PhotoServerError.WrongKey), checkKey("sec\nret"))
        assertEquals(Err(PhotoServerError.WrongKey), checkKey("sękret"))
        assertEquals(emptyList(), requests)
    }

    private suspend fun recognise(client: HttpClient = this.client) =
        HttpPhotoServer(client, TestNetworkConfig)
            .recognise(
                PhotoServerCredentials.Decrypted(address, "secret"),
                photo,
                listOf(ham, bread),
            )

    private suspend fun send(update: PhotoUpdate) =
        HttpPhotoServer(client, TestNetworkConfig)
            .send(PhotoServerCredentials.Decrypted(address, "secret"), update)

    private suspend fun checkKey(key: String) =
        HttpPhotoServer(client, TestNetworkConfig)
            .checkKey(PhotoServerCredentials.Decrypted(address, key))
}
