package com.maksimowiczm.foodyou.features

import com.maksimowiczm.foodyou.features.diary.diary
import com.maksimowiczm.foodyou.features.fooddatacentral.foodDataCentral
import com.maksimowiczm.foodyou.features.home.home
import com.maksimowiczm.foodyou.features.language.language
import com.maksimowiczm.foodyou.features.meal.meal
import com.maksimowiczm.foodyou.features.onboarding.onboarding
import com.maksimowiczm.foodyou.features.openfoodfacts.openFoodFacts
import com.maksimowiczm.foodyou.features.personalization.personalization
import com.maksimowiczm.foodyou.features.privacy.privacy
import com.maksimowiczm.foodyou.features.profile.profile
import com.maksimowiczm.foodyou.features.settings.settings
import com.maksimowiczm.foodyou.features.userproduct.userProduct
import com.maksimowiczm.foodyou.features.userrecipe.userRecipe
import io.github.psm8.kcalibi.features.assumedeating.assumedEating
import io.github.psm8.kcalibi.features.dailygoal.dailyGoal
import io.github.psm8.kcalibi.features.leftovercheck.leftoverCheck
import io.github.psm8.kcalibi.features.packaging.packaging
import io.github.psm8.kcalibi.features.photologging.photoLogging
import io.github.psm8.kcalibi.features.shopreceipts.shopReceipts
import io.github.psm8.kcalibi.features.stash.stash
import org.koin.dsl.module

val featuresModule = module {
    diary()
    onboarding()
    home()
    language()
    meal()
    personalization()
    userProduct()
    userRecipe()
    foodDataCentral()
    openFoodFacts()
    photoLogging()
    privacy()
    profile()
    settings()
    shopReceipts()
    stash()
    assumedEating()
    dailyGoal()
    leftoverCheck()
    packaging()
}
