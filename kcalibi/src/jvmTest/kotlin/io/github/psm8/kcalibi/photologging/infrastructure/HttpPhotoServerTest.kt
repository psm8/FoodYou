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
import io.github.psm8.kcalibi.receiptmatching.LineAnswer
import io.github.psm8.kcalibi.receiptmatching.NameSuggestion
import io.github.psm8.kcalibi.receiptmatching.SentLine
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate

class HttpPhotoServerTest {
    private val ham =
        ListedFood(FoodSnapshotId.OpenFoodFacts("590"), "Ham", plainName = "Plain ham")
    private val bread = ListedFood(FoodSnapshotId.OpenFoodFacts("591"), "Bread")
    private val photo = "a photo".encodeToByteArray()

    private val photoId = Uuid.random()

    private val skyrLine =
        SentLine(
            shop = "biedronka",
            name = "SkyrNat150",
            barcode = "5900000000001",
            amount = 2.0,
            perKilogram = false,
            price = 2.5,
            date = LocalDate(2026, 1, 10),
        )
    private val cheeseLine =
        SentLine(
            shop = "biedronka",
            name = "SerGouda",
            productNumber = "1234567",
            amount = 0.62,
            perKilogram = true,
            price = 31.99,
            date = LocalDate(2026, 1, 10),
        )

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
    fun send_deletions_deleteThePhotosOfOneFoodOrAllPhotosOrAllLines() = runTest {
        status = 204

        assertEquals(Ok(Unit), send(PhotoUpdate.DeletePhotosOf(ham.id)))
        assertEquals(Ok(Unit), send(PhotoUpdate.DeleteAll))
        assertEquals(Ok(Unit), send(PhotoUpdate.DeleteLineMatches))

        assertEquals(
            listOf(
                "DELETE /photos/by-food foodId=OPEN_FOOD_FACTS:590",
                "DELETE /photos null",
                "DELETE /line-matches null",
            ),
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
    fun suggest_sendsLinesAndFoodsAndReadsEachAnswer() = runTest {
        answer =
            """
            {"suggestions": [
             {"answer": {"type": "listed", "id": "OPEN_FOOD_FACTS:590"}, "unsure": false},
             {"answer": {"type": "public", "database": "open_food_facts", "id": "592",
              "name": "Skyr", "brands": "", "packSize": "150 g"}, "unsure": true},
             {"answer": {"type": "public", "database": "swiss", "id": "7", "name": "Apple",
              "brands": "", "packSize": ""}, "unsure": false},
             {"answer": {"type": "name_only", "name": "Curd snack"}, "unsure": true},
             {"answer": {"type": "not_food"}, "unsure": false},
             {"answer": {"type": "listed", "id": "OPEN_FOOD_FACTS:591"}, "unsure": true}]}
            """
        val lines = listOf(skyrLine, cheeseLine, skyrLine, skyrLine, skyrLine, skyrLine)

        assertEquals(
            Ok(
                listOf(
                    NameSuggestion.Food(ham.id, "Plain ham", isUnsure = false),
                    NameSuggestion.Food(FoodSnapshotId.OpenFoodFacts("592"), "Skyr", true),
                    NameSuggestion.Food(FoodSnapshotId.SwissFoodComposition(7), "Apple", false),
                    NameSuggestion.NameOnly("Curd snack", isUnsure = true),
                    NameSuggestion.NotFood(isUnsure = false),
                    NameSuggestion.Food(bread.id, "Bread", isUnsure = true),
                )
            ),
            suggest(lines),
        )
        val request = requests.single()
        assertEquals("POST /name-suggestions", "${request.method} ${request.path}")
        assertEquals("Bearer secret", request.authorization)
        assertEquals("application/json", request.contentType)
        assertEquals(
            """{"lines":[$SKYR_JSON,$CHEESE_JSON,$SKYR_JSON,$SKYR_JSON,$SKYR_JSON,$SKYR_JSON],""" +
                """"foods":[{"id":"OPEN_FOOD_FACTS:590","name":"Ham"},""" +
                """{"id":"OPEN_FOOD_FACTS:591","name":"Bread"}]}""",
            request.body,
        )
    }

    @Test
    fun suggest_noAnswer_saysWhy() = runTest {
        suspend fun errorFor(refused: Int): Any {
            status = refused
            return suggest()
        }

        assertEquals(Err(PhotoServerError.Refused), errorFor(400))
        assertEquals(Err(PhotoServerError.WrongKey), errorFor(401))
        assertEquals(Err(PhotoServerError.DailyLimitReached), errorFor(429))
        assertEquals(Err(PhotoServerError.ServerFailed), errorFor(503))
        assertEquals(
            Err(PhotoServerError.ServerFailed),
            suggest(client = failingHttpClient(HttpRequestTimeoutException(address, 60_000))),
        )
        assertEquals(
            Err(PhotoServerError.NoConnection),
            suggest(client = failingHttpClient(IOException("offline"))),
        )
    }

    @Test
    fun suggest_answerItCannotUse_isAFailureOfTheServer() = runTest {
        suspend fun suggested(vararg answers: String): Any {
            answer =
                answers.joinToString(prefix = """{"suggestions": [""", postfix = "]}") {
                    """{"answer": $it, "unsure": false}"""
                }
            return suggest()
        }

        assertEquals(
            Ok(listOf(NameSuggestion.NotFood(isUnsure = false))),
            suggested("""{"type": "not_food"}"""),
        )
        mapOf(
                "unknown type" to arrayOf("""{"type": "recipe", "id": "1"}"""),
                "not among the foods" to
                    arrayOf("""{"type": "listed", "id": "OPEN_FOOD_FACTS:999"}"""),
                "unknown database" to
                    arrayOf("""{"type": "public", "database": "usda", "id": "1", "name": "A"}"""),
                "no number" to
                    arrayOf("""{"type": "public", "database": "swiss", "id": "a", "name": "A"}"""),
                "one too few" to emptyArray(),
            )
            .forEach { (case, answers) ->
                assertEquals(Err(PhotoServerError.ServerFailed), suggested(*answers), case)
            }
    }

    @Test
    fun send_lineMatches_saysWhatEachLineIsAndWhen() = runTest {
        status = 204
        val at = Instant.parse("2026-01-10T18:00:00.5Z")
        suspend fun remember(line: SentLine, answer: LineAnswer) =
            assertEquals(Ok(Unit), send(PhotoUpdate.RememberLineMatch(line, answer, at)))

        remember(skyrLine, LineAnswer.Listed("USER_PRODUCT:1", "Skyr, 150 g"))
        remember(cheeseLine, LineAnswer.Public("swiss", "7", "Cheese"))
        remember(cheeseLine, LineAnswer.NotFood)

        assertEquals(
            listOf(
                """{"line":$SKYR_JSON,"answer":{"type":"listed","id":"USER_PRODUCT:1",""" +
                    """"name":"Skyr, 150 g"},"matchedAt":"2026-01-10T18:00:00.500Z"}""",
                """{"line":$CHEESE_JSON,"answer":{"type":"public","database":"swiss","id":"7",""" +
                    """"name":"Cheese"},"matchedAt":"2026-01-10T18:00:00.500Z"}""",
                """{"line":$CHEESE_JSON,"answer":{"type":"not_food"},""" +
                    """"matchedAt":"2026-01-10T18:00:00.500Z"}""",
            ),
            requests.map { it.body },
        )
        assertEquals(
            setOf("POST /line-matches Bearer secret application/json"),
            requests
                .map { "${it.method} ${it.path} ${it.authorization} ${it.contentType}" }
                .toSet(),
        )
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

    private suspend fun suggest(
        lines: List<SentLine> = listOf(skyrLine),
        client: HttpClient = this.client,
    ) =
        HttpPhotoServer(client, TestNetworkConfig)
            .suggest(
                PhotoServerCredentials.Decrypted(address, "secret"),
                lines,
                listOf(ham, bread),
            )

    private suspend fun send(update: PhotoUpdate) =
        HttpPhotoServer(client, TestNetworkConfig)
            .send(PhotoServerCredentials.Decrypted(address, "secret"), update)

    private suspend fun checkKey(key: String) =
        HttpPhotoServer(client, TestNetworkConfig)
            .checkKey(PhotoServerCredentials.Decrypted(address, key))

    private companion object {
        const val SKYR_JSON =
            """{"shop":"biedronka","name":"SkyrNat150","barcode":"5900000000001","amount":2.0,"perKilogram":false,"price":2.5,"date":"2026-01-10"}"""
        const val CHEESE_JSON =
            """{"shop":"biedronka","name":"SerGouda","productNumber":"1234567","amount":0.62,"perKilogram":true,"price":31.99,"date":"2026-01-10"}"""
    }
}
