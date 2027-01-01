package io.github.psm8.kcalibi.photologging.infrastructure

import com.maksimowiczm.foodyou.common.Err
import com.maksimowiczm.foodyou.common.Ok
import com.maksimowiczm.foodyou.common.Result
import com.maksimowiczm.foodyou.common.domain.food.FoodSnapshotId
import com.maksimowiczm.foodyou.common.domain.grams
import com.maksimowiczm.foodyou.common.infrastructure.network.NetworkConfig
import com.maksimowiczm.foodyou.common.infrastructure.room.FoodSnapshotIdConverter
import io.github.psm8.kcalibi.photologging.domain.ListedFood
import io.github.psm8.kcalibi.photologging.domain.NameSuggestion
import io.github.psm8.kcalibi.photologging.domain.OPEN_FOOD_FACTS
import io.github.psm8.kcalibi.photologging.domain.PhotoPurpose
import io.github.psm8.kcalibi.photologging.domain.PhotoServer
import io.github.psm8.kcalibi.photologging.domain.PhotoServerCredentials
import io.github.psm8.kcalibi.photologging.domain.PhotoServerError
import io.github.psm8.kcalibi.photologging.domain.PhotoUpdate
import io.github.psm8.kcalibi.photologging.domain.RecognisedFood
import io.github.psm8.kcalibi.photologging.domain.Recognition
import io.github.psm8.kcalibi.photologging.domain.SWISS_DATABASE
import io.github.psm8.kcalibi.photologging.domain.SentLine
import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.http.userAgent
import kotlin.time.Duration.Companion.seconds
import kotlinx.io.IOException
import kotlinx.serialization.json.Json

/** The server answers within 25 seconds once it has the photo. */
private val ANSWER_TIMEOUT = 35.seconds

/** Leaves time to send the photo over a slow connection as well. */
private val REQUEST_TIMEOUT = 60.seconds

private val CONNECT_TIMEOUT = 10.seconds

internal fun photoServerHttpClient() = HttpClient {
    // On by default. A redirect would send the key to an address the user did not enter.
    followRedirects = false
    install(HttpTimeout) {
        connectTimeoutMillis = CONNECT_TIMEOUT.inWholeMilliseconds
        socketTimeoutMillis = ANSWER_TIMEOUT.inWholeMilliseconds
        requestTimeoutMillis = REQUEST_TIMEOUT.inWholeMilliseconds
    }
}

internal class HttpPhotoServer(
    private val client: HttpClient,
    private val networkConfig: NetworkConfig,
) : PhotoServer {
    // The server can add fields to its answer.
    private val json = Json { ignoreUnknownKeys = true }

    // The server keeps these ids, so they are the ones the app stores itself.
    private val idConverter = FoodSnapshotIdConverter()

    override suspend fun checkKey(
        credentials: PhotoServerCredentials.Decrypted
    ): Result<Unit, PhotoServerError> =
        call(credentials) {
            val response = client.get("${credentials.address}/key") { authorize(credentials) }
            if (response.status == HttpStatusCode.NoContent) Ok() else Err(response.toError())
        }

    override suspend fun recognise(
        credentials: PhotoServerCredentials.Decrypted,
        photo: ByteArray,
        foods: List<ListedFood>,
    ): Result<Recognition, PhotoServerError> =
        call(credentials) {
            val foodsById = foods.associateBy { idConverter.fromId(it.id) }
            val response =
                client.post("${credentials.address}/recognitions") {
                    authorize(credentials)
                    setBody(
                        requestBody(
                            photo,
                            foodsById.map { (id, it) -> ListedFoodNetwork(id, it.name) },
                        )
                    )
                }
            if (response.status == HttpStatusCode.OK) parse(response.bodyAsText(), foodsById)
            else Err(response.toError())
        }

    override suspend fun suggest(
        credentials: PhotoServerCredentials.Decrypted,
        lines: List<SentLine>,
        foods: List<ListedFood>,
    ): Result<List<NameSuggestion>, PhotoServerError> =
        call(credentials) {
            val foodsById = foods.associateBy { idConverter.fromId(it.id) }
            val body =
                NameSuggestionRequestNetwork(
                    lines,
                    foodsById.map { (id, it) -> ListedFoodNetwork(id, it.name) },
                )
            val response =
                client.post("${credentials.address}/name-suggestions") {
                    authorize(credentials)
                    setBody(TextContent(json.encodeToString(body), ContentType.Application.Json))
                }
            if (response.status != HttpStatusCode.OK) return@call Err(response.toError())
            val suggestions = parseSuggestions(response.bodyAsText(), foodsById)
            if (suggestions?.size == lines.size) Ok(suggestions)
            else Err(PhotoServerError.ServerFailed)
        }

    override suspend fun send(
        credentials: PhotoServerCredentials.Decrypted,
        update: PhotoUpdate,
    ): Result<Unit, PhotoServerError> =
        call(credentials) {
            val photos = "${credentials.address}/photos"
            val lineMatches = "${credentials.address}/line-matches"
            val response =
                when (update) {
                    is PhotoUpdate.Confirm ->
                        client.put("$photos/${update.photoId}") {
                            authorize(credentials)
                            setBody(requestBody(update))
                        }

                    is PhotoUpdate.DeletePhotosOf ->
                        client.delete("$photos/by-food") {
                            authorize(credentials)
                            parameter("foodId", idConverter.fromId(update.foodId))
                        }

                    PhotoUpdate.DeleteAll -> client.delete(photos) { authorize(credentials) }

                    is PhotoUpdate.RememberLineMatch ->
                        client.post(lineMatches) {
                            authorize(credentials)
                            setBody(requestBody(update))
                        }

                    PhotoUpdate.DeleteLineMatches ->
                        client.delete(lineMatches) { authorize(credentials) }
                }
            if (response.status == HttpStatusCode.NoContent) Ok() else Err(response.toError())
        }

    private fun requestBody(confirmation: PhotoUpdate.Confirm): TextContent {
        val body =
            ConfirmationNetwork(
                foodId = idConverter.fromId(confirmation.foodId),
                diaryEntryId = confirmation.diaryEntryId?.id?.toString(),
                grams = confirmation.weight.grams,
                meaning = confirmation.purpose.meaning,
            )
        return TextContent(json.encodeToString(body), ContentType.Application.Json)
    }

    // Not by its type, which the server does not know.
    private fun requestBody(match: PhotoUpdate.RememberLineMatch) =
        TextContent(
            json.encodeToString(PhotoUpdate.RememberLineMatch.serializer(), match),
            ContentType.Application.Json,
        )

    /** The server only knows what happened to the food. New food is all there, so it is left. */
    private val PhotoPurpose.meaning: String
        get() =
            when (this) {
                PhotoPurpose.Eaten -> "eaten"
                PhotoPurpose.Left,
                PhotoPurpose.New -> "left"
                PhotoPurpose.ThrownAway -> "thrown_away"
            }

    private fun HttpRequestBuilder.authorize(credentials: PhotoServerCredentials.Decrypted) {
        userAgent(networkConfig.userAgent)
        bearerAuth(credentials.key)
        // The server can close an idle connection just before the next photo, which then fails.
        // Sending it again would count twice for the daily limit, so no connection is reused.
        header(HttpHeaders.Connection, "close")
    }

    private fun requestBody(photo: ByteArray, foods: List<ListedFoodNetwork>) =
        MultiPartFormDataContent(
            formData {
                append(
                    "photo",
                    photo,
                    headersOf(
                        HttpHeaders.ContentType to listOf(ContentType.Image.JPEG.toString()),
                        HttpHeaders.ContentDisposition to listOf("filename=\"photo.jpg\""),
                    ),
                )
                append(
                    "foods",
                    json.encodeToString(foods),
                    headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        )

    private suspend fun <T> call(
        credentials: PhotoServerCredentials.Decrypted,
        block: suspend () -> Result<T, PhotoServerError>,
    ): Result<T, PhotoServerError> {
        // No header can hold another character, and the error about it would show the key.
        if (!credentials.key.all { it in '!'..'~' }) return Err(PhotoServerError.WrongKey)

        return try {
            block()
        } catch (_: HttpRequestTimeoutException) {
            Err(PhotoServerError.ServerFailed)
        } catch (_: SocketTimeoutException) {
            Err(PhotoServerError.ServerFailed)
        } catch (_: IOException) {
            Err(PhotoServerError.NoConnection)
        }
    }

    private fun HttpResponse.toError(): PhotoServerError =
        when (status) {
            HttpStatusCode.Unauthorized -> PhotoServerError.WrongKey
            HttpStatusCode.TooManyRequests -> PhotoServerError.DailyLimitReached
            HttpStatusCode.BadRequest,
            HttpStatusCode.Gone -> PhotoServerError.Refused
            else -> PhotoServerError.ServerFailed
        }

    /** Null when the app does not understand the answer. */
    private fun parseSuggestions(
        answer: String,
        foodsById: Map<String, ListedFood>,
    ): List<NameSuggestion>? =
        try {
            json.decodeFromString<NameSuggestionsNetwork>(answer).suggestions.map {
                it.toSuggestion(foodsById)
            }
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun NameSuggestionNetwork.toSuggestion(
        foodsById: Map<String, ListedFood>
    ): NameSuggestion =
        when (answer) {
            is SuggestedAnswerNetwork.Listed -> {
                val food = requireNotNull(foodsById[answer.id]) { "Not among the foods sent" }
                NameSuggestion.Food(food.id, food.name, unsure)
            }
            is SuggestedAnswerNetwork.Public ->
                NameSuggestion.Food(answer.toFoodId(), answer.name, unsure)
            is SuggestedAnswerNetwork.NameOnly -> NameSuggestion.NameOnly(answer.name, unsure)
            SuggestedAnswerNetwork.NotFood -> NameSuggestion.NotFood(unsure)
        }

    private fun SuggestedAnswerNetwork.Public.toFoodId(): FoodSnapshotId.Tracked =
        when (database) {
            OPEN_FOOD_FACTS -> FoodSnapshotId.OpenFoodFacts(id)
            SWISS_DATABASE -> FoodSnapshotId.SwissFoodComposition(id.toLong())
            else -> throw IllegalArgumentException("Unknown database")
        }

    /** An answer the app does not understand counts as a failure of the server. */
    private fun parse(
        answer: String,
        foodsById: Map<String, ListedFood>,
    ): Result<Recognition, PhotoServerError> {
        val recognition =
            try {
                json.decodeFromString<RecognitionNetwork>(answer)
            } catch (_: IllegalArgumentException) {
                // Also what a photoId that is no UUID throws.
                return Err(PhotoServerError.ServerFailed)
            }
        val food =
            when (val food = recognition.food) {
                is FoodNetwork.Listed ->
                    RecognisedFood.Listed(
                        id = foodsById[food.id]?.id ?: return Err(PhotoServerError.ServerFailed),
                        isUnsure = food.unsure,
                    )
                is FoodNetwork.Loose -> RecognisedFood.Loose(food.name)
                FoodNetwork.PackagedProduct -> RecognisedFood.UnknownPackage
                FoodNetwork.UnknownMeal -> RecognisedFood.UnknownMeal
            }
        // A scale zeroed with a container on it shows less than zero once that is lifted.
        val grams = (recognition.scale as? ScaleNetwork.Weight)?.grams?.takeIf { it >= 0 }
        return Ok(
            Recognition(
                photoId = recognition.photoId,
                food = food,
                weight = grams?.grams,
                isWithoutScale = recognition.scale == ScaleNetwork.Missing,
                hasPackaging = recognition.packaging,
            )
        )
    }
}
