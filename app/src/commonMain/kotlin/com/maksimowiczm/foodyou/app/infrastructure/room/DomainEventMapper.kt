package com.maksimowiczm.foodyou.app.infrastructure.room

import com.maksimowiczm.foodyou.account.domain.AccountEvent
import com.maksimowiczm.foodyou.analytics.domain.AnalyticsEvent
import com.maksimowiczm.foodyou.common.event.DomainEvent
import com.maksimowiczm.foodyou.fooddiary.domain.FoodDiaryEntryEvent
import com.maksimowiczm.foodyou.fooddiary.domain.QuickFoodDiaryEntryEvent
import com.maksimowiczm.foodyou.mealplan.domain.MealPlanEvent
import com.maksimowiczm.foodyou.search.domain.SearchHistoryEvent
import com.maksimowiczm.foodyou.userproduct.domain.UserProductEvent
import com.maksimowiczm.foodyou.userrecipe.domain.UserRecipeEvent
import io.github.psm8.kcalibi.assumedeating.EatingHabitsEvent
import io.github.psm8.kcalibi.assumedeating.ScalePhotoEvent
import io.github.psm8.kcalibi.assumedeating.SkipEvent
import io.github.psm8.kcalibi.assumedeating.UsePlanEvent
import io.github.psm8.kcalibi.dailygoal.DailyGoalEvent
import io.github.psm8.kcalibi.packaging.PackagingWeightEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptEvent
import io.github.psm8.kcalibi.shopreceipts.ReceiptFoodEvent
import io.github.psm8.kcalibi.stash.domain.BatchEvent
import io.github.psm8.kcalibi.stash.domain.StashListEvent
import io.github.psm8.kcalibi.stash.domain.StashSourceEvent
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic

internal object DomainEventMapper {
    fun toDomainEvent(entity: DomainEventEntity): DomainEvent =
        roomEventJson.decodeFromString(
            PolymorphicSerializer(DomainEvent::class),
            entity.payloadJson,
        )

    fun toRoomStoredEventEntity(
        event: DomainEvent,
        stream: String,
        dbId: Uuid,
        persistedAtTimestamp: Instant,
    ): DomainEventEntity =
        DomainEventEntity(
            dbId = dbId,
            eventStream = stream,
            payloadJson =
                roomEventJson.encodeToString(PolymorphicSerializer(DomainEvent::class), event),
            persistedAtEpochMs = persistedAtTimestamp.toEpochMilliseconds(),
        )
}

@OptIn(ExperimentalSerializationApi::class)
private val roomEventJson = Json {
    serializersModule = SerializersModule {
        polymorphic(DomainEvent::class) {
            subclassesOfSealed<AnalyticsEvent>()
            subclassesOfSealed<AccountEvent>()
            subclassesOfSealed<UserProductEvent>()
            subclassesOfSealed<UserRecipeEvent>()
            subclassesOfSealed<SearchHistoryEvent>()
            subclassesOfSealed<FoodDiaryEntryEvent>()
            subclassesOfSealed<QuickFoodDiaryEntryEvent>()
            subclassesOfSealed<MealPlanEvent>()
            subclassesOfSealed<StashListEvent>()
            subclassesOfSealed<BatchEvent>()
            subclassesOfSealed<StashSourceEvent>()
            subclassesOfSealed<UsePlanEvent>()
            subclassesOfSealed<SkipEvent>()
            subclassesOfSealed<ScalePhotoEvent>()
            subclassesOfSealed<EatingHabitsEvent>()
            subclassesOfSealed<DailyGoalEvent>()
            subclassesOfSealed<PackagingWeightEvent>()
            subclassesOfSealed<ReceiptEvent>()
            subclassesOfSealed<ReceiptFoodEvent>()
        }
    }
    explicitNulls = false
}
