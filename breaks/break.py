"""Breaks the app on purpose. Usage: python3 breaks/break.py <group>. Prints the scenes that must fail."""
import re, sys
K = 'kcalibi/src/commonMain/kotlin/io/github/psm8/kcalibi/'
A = 'app/src/commonMain/kotlin/io/github/psm8/kcalibi/features/'
F = 'app/src/commonMain/kotlin/com/maksimowiczm/foodyou/'
S = 'app/src/commonMain/composeResources/'
E = K + 'assumedeating/AssumedEatingService.kt'
L = K + 'assumedeating/LeftoverCheck.kt'
G = {
 '1': [
  ('boughtFoodCounts', E, '            plan(foods.filter { it.id in added.ids }, addedAt) +\n', '            plan(foods.filter { it.id in added.ids && added.ids.isEmpty() }, addedAt) +\n'),
  ('orderOfCards', F + 'features/personalization/HomeCardsSection.kt', 'onMove = { onMove(card, it) }', 'onMove = { onMove(card, 0) }'),
  ('privacyOnFirstStart', S + 'values/strings.xml', re.compile(r'(name="onboarding_privacy_tip">)[^<]*'), r'\1This app respects your privacy. All your data stays on your device.'),
  ('privacyInPolish', S + 'values-pl-rPL/strings.xml', re.compile(r'\n[^\n]*name="onboarding_privacy_tip"[^\n]*'), ''),
  ('privacyInGerman', S + 'values-de-rDE/strings.xml', '</resources>', '    <string name="onboarding_privacy_tip">Diese App respektiert deine Privatsphäre, deine Informationen bleiben privat.</string>\n</resources>'),
  ('about', F + 'app/infrastructure/FoodYouConfig.kt', 'originalAppUri = "https://github.com/maksimowiczm/FoodYou"', 'originalAppUri = "https://example.org/"'),
  ('donations', S + 'values/strings.xml', 'Support the author of Food You', 'Support Kcalibi'),
  ('crashReport', F + 'app/infrastructure/FoodYouConfig.kt', 'bugReportUri = "https://github.com/psm8/FoodYou/issues"', 'bugReportUri = "https://example.org/"'),
  ('earlierDaysKeepTheirGoal', K + 'dailygoal/DailyGoals.kt', 'changes.lastOrNull { it.from <= date }', 'changes.lastOrNull()'),
  ('dishFromTheStash', E, 'NewBatch(id, purchase.food, stashId, purchase.takesIngredients)', 'NewBatch(id, purchase.food, stashId, false)'),
  ('photoOfNewFood', E, '                    unsaved.filterIsInstance<ConfirmedPhoto.New>().map {', '                    unsaved.filterIsInstance<ConfirmedPhoto.New>().drop(1).map {'),
  ('packagingWeight', K + 'packaging/PackagingOnScale.kt', 'weight != null && (isSubtractionChosen ?: isSeen)', 'weight != null && isSubtractionChosen == true && !isSeen'),
  ('twoPacks', L, 'takeOldestFirst(expected, expected.sum() - found)', 'takeOldestFirst(expected.reversed(), expected.sum() - found).reversed()'),
  ('severalFoods', L, 'FoodLeft.Nothing -> 0.0', 'FoodLeft.Nothing -> batches.sumOf { it.gramsLeft }'),
 ],
 '2': [
  ('foodLastsAWeek', K + 'assumedeating/UsePeriod.kt', 'firstDay.plus(count, DateTimeUnit.DAY)', 'firstDay.plus(if (count == 7) 8 else count, DateTimeUnit.DAY)'),
  ('snacksInOnePlace', E, 'val meals = AssumedMeals(mealPlan, habits.otherFoodMealIn(mealPlan))', 'val meals = AssumedMeals(mealPlan, habits.otherFoodMealIn(mealPlan).takeIf { batches.isEmpty() })'),
  ('foodNotEaten', K + 'assumedeating/AssumedPortion.kt', 'if (Skip(meal.date, meal.meal.id) in skips) continue', 'if (Skip(meal.date, meal.meal.id) in skips && remaining < 0) continue'),
  ('loggedFoodCountsOnce dailyGoal', A + 'dailygoal/GoalCardUiState.kt', 'total = foods.calories(unit),', 'total = (foods + foods.filterIsInstance<HomeFoodState.Assumed>()).calories(unit),'),
  ('leftoversMoveOn', L, 'else ended.map { batch.portion(gone[index] / ended.size, it.time, it.meal) }', 'else ended.takeLast(1).map { batch.portion(gone[index], it.time, it.meal) }'),
  ('thrownAway', L, 'val isEaten = !isThrownAway && gone', 'val isEaten = (!isThrownAway || batches.isNotEmpty()) && gone'),
  ('correctOnePack', E, 'checkLeftovers(batch, FoodLeft.Amount(left), isThrownAway, meals, now)', 'checkLeftovers(batch, FoodLeft.Amount(left), isThrownAway || batch.isNotEmpty(), meals, now)'),
  ('photoOfLeftovers', K + 'assumedeating/ConfirmedPhoto.kt', 'return if (onScale.difference == 0.0) FoodLeft.Everything', 'return if (onScale.difference <= 0.0) FoodLeft.Everything'),
  ('photoOfEatenFood', E, 'unsaved.filterIsInstance<ConfirmedPhoto.Eaten>().map { it.entry }', 'unsaved.filterIsInstance<ConfirmedPhoto.Eaten>().drop(1).map { it.entry }'),
  ('aWeekLater', L, 'RECENT_DAYS = 7', 'RECENT_DAYS = 30'),
 ],
 '3': [
  ('planChanges', E, 'store(setPlan(id, batch.addedAt, at, planned), remember(listOf(food to choice)))', 'if (planned.period == null) store(setPlan(id, batch.addedAt, at, planned), remember(listOf(food to choice)))'),
  ('foodForItsMeal', K + 'assumedeating/AssumedMeals.kt', '.filter { it.id in suitedMeals }', '.filter { it.id in suitedMeals && suitedMeals.isEmpty() }'),
  ('bigPurchaseAsks', E, '        } + remember(planned.map { it.purchase.food.id to it.purchase.choice })', '        } + remember(planned.drop(1).map { it.purchase.food.id to it.purchase.choice })'),
  ('nothingEatenForLunch', K + 'assumedeating/AssumedPortion.kt', 'if (Skip(meal.date, meal.meal.id) in skips) continue', 'if (Skip(meal.date, meal.meal.id) in skips && remaining < 0) continue'),
  ('about', S + 'values/strings.xml', 'It comes without warranty and is not connected to or endorsed by the author of Food You.', 'It comes without warranty.'),
  ('photoOfLeftovers', K + 'photologging/infrastructure/HttpPhotoServer.kt', '                PhotoPurpose.Left,\n                PhotoPurpose.New -> "left"', '                PhotoPurpose.Left,\n                PhotoPurpose.New -> "eaten"'),
  ('photoOfEatenFood', K + 'photologging/infrastructure/HttpPhotoServer.kt', 'PhotoPurpose.Eaten -> "eaten"', 'PhotoPurpose.Eaten -> "left"'),
 ],
 '4': [
  ('boughtFoodCounts foodLastsAWeek', F + 'features/home/ui/HomeScreen.kt', '                                                    state = currentMeal,', '                                                    state = currentMeal.copy(foods = emptyList()),'),
  ('bigPurchaseAsks', K + 'assumedeating/EatingHabits.kt', 'energy > (dailyGoal ?: energyWorthAsking)', 'energy > (dailyGoal ?: energyWorthAsking) * 1000.0'),
  ('thrownAway', L, 'left = (expected[index] - gone[index] + added)', 'left = (expected[index] - (if (isThrownAway) 0.0 else gone[index]) + added)'),
  ('dishFromTheStash', A + 'assumedeating/DishIngredients.kt', 'offer.ingredients.forEach {', 'offer.ingredients.drop(1).forEach {'),
 ],
 '5': [
  ('correctOnePack', E, 'checkLeftovers(batch, FoodLeft.Amount(left), isThrownAway, meals, now)', 'checkLeftovers(batch, FoodLeft.Amount(left), isThrownAway || batch.isNotEmpty(), meals, now)'),
  ('about', F + 'app/infrastructure/FoodYouConfig.kt', 'originalAppUri = "https://github.com/maksimowiczm/FoodYou"', 'originalAppUri = "https://github.com/psm8/FoodYou"'),
  ('crashReport', F + 'app/infrastructure/FoodYouConfig.kt', 'bugReportUri = "https://github.com/psm8/FoodYou/issues"', 'bugReportUri = "https://github.com/maksimowiczm/FoodYou/issues"'),
  ('donations', F + 'features/settings/SettingsScreen.kt', 'openUri("https://ko-fi.com/maksimowiczm/5")', 'openUri("https://ko-fi.com/")'),
  ('privacyOnFirstStart', F + 'features/onboarding/BeforeYouStartScreen.kt', 'uriHandler.openUri(appConfig.privacyPolicyUri)', 'uriHandler.openUri(appConfig.sourceCodeUri)'),
  ('privacyInSettings', F + 'features/privacy/PrivacyScreen.kt', 'Text(stringResource(Res.string.onboarding_privacy_tip))', 'Text(stringResource(Res.string.app_name))'),
 ],
 '6': [
  ('planChanges', E, 'store(setPlan(id, batch.addedAt, at, planned), remember(listOf(food to choice)))', 'if (planned.period == null) store(setPlan(id, batch.addedAt, at, planned), remember(listOf(food to choice)))'),
  ('privacyInSettings', F + 'features/privacy/PrivacyScreen.kt', 'privacyPolicyUri: String = LocalAppConfig.current.privacyPolicyUri', 'privacyPolicyUri: String = LocalAppConfig.current.sourceCodeUri'),
  ('privacyOnFirstStart', S + 'values/strings.xml', ' go to that server and to an AI provider.', ' go to that server.'),
  ('thrownAway', L, 'val isEaten = !isThrownAway && gone', 'val isEaten = (!isThrownAway || batches.isNotEmpty()) && gone'),
 ],
 '7': [
  ('photoOfNewFood', 'app/src/commonMain/kotlin/io/github/psm8/kcalibi/features/photologging/ScalePhotoViewModel.kt', '            PhotoPurpose.Eaten ->\n                ConfirmedPhoto.Eaten(', '            PhotoPurpose.Eaten, PhotoPurpose.New ->\n                ConfirmedPhoto.Eaten('),
  ('privacyInSettings', F + 'features/privacy/PrivacyScreen.kt', 'privacyPolicyUri: String = LocalAppConfig.current.privacyPolicyUri', 'privacyPolicyUri: String = LocalAppConfig.current.sourceCodeUri'),
 ],
 '8': [
  ('severalFoods', L, 'FoodLeft.Everything -> batches.sumOf { it.gramsLeft }', 'FoodLeft.Everything -> batches.sumOf { it.gramsLeft } * 0.0'),
  ('leftoversMoveOn', L, 'loggedMealId = current?.id,', 'loggedMealId = current?.id ?: meals.suitedMealAt(batch.usePlans, now.time).id,'),
  ('packagingWeight', E, 'storePackagingWeights(packagingWeights),', 'storePackagingWeights(packagingWeights.take(0)),'),
  ('about', S + 'values/strings.xml', '>Special thanks to<', '>Thanks<'),
  ('crashReport', 'androidApp/src/main/kotlin/com/maksimowiczm/foodyou/CrashReportActivity.kt', 'message = errorMessage,', 'message = "",'),
 ],
 '9': [
  ('dishFromTheStash', E, '            plan(foods.filter { it.id in added.ids }, addedAt) +\n', '            plan(foods.filter { it.id in added.ids && added.ids.isEmpty() }, addedAt) +\n'),
  ('about', F + 'app/infrastructure/FoodYouConfig.kt', 'licenseUri = "https://www.gnu.org/licenses/gpl-3.0.html"', 'licenseUri = "https://www.gnu.org/"'),
 ],
 '10': [
  ('severalFoods', L, 'val isEaten = !isThrownAway && gone', 'val isEaten = !isThrownAway && left != FoodLeft.Nothing && gone'),
  ('correctOnePack', L, 'loggedMealId = current?.id,', 'loggedMealId = null,'),
  ('about', S + 'values/strings.xml', 'It comes without warranty and is not connected', 'It is not connected'),
  ('bigPurchaseAsks', E, '        } + remember(planned.map { it.purchase.food.id to it.purchase.choice })', '        } + remember(planned.drop(1).map { it.purchase.food.id to it.purchase.choice })'),
 ],
 '11': [
  ('correctOnePack', L, 'loggedMealId = current?.id,', 'loggedMealId = null,'),
 ],
 '12': [
  ('foodNotEaten nothingEatenForLunch', K + 'assumedeating/AssumedPortion.kt', 'if (Skip(meal.date, meal.meal.id) in skips) continue', 'if (Skip(meal.date, meal.meal.id) in skips && remaining < 0) continue'),
  ('aWeekLater', L, 'RECENT_DAYS = 7', 'RECENT_DAYS = 30'),
  ('twoPacks', L, 'takeOldestFirst(expected, expected.sum() - found)', 'takeOldestFirst(expected.reversed(), expected.sum() - found).reversed()'),
  ('about', F + 'features/about/ContributorsScreen.kt', 'items = contributors,', 'items = contributors.take(0),'),
  ('leftoversMoveOn', 'androidApp/src/main/kotlin/com/maksimowiczm/foodyou/FoodYouAbstractActivity.kt', 'foodDiaryEntryTimestamps = timestampsPref.enabled,', 'foodDiaryEntryTimestamps = timestampsPref.enabled && !timestampsPref.enabled,'),
 ],
 '13': [
  ('foodLastsAWeek', K + 'assumedeating/AssumedPortion.kt', 'if (remaining <= 0) break', 'if (remaining <= 0 || mealIndex == 6) break'),
 ],
 '14': [
  ('privacyOnFirstStart privacyInSettings', 'app/src/commonMain/composeResources/values/strings.xml', 'your photos and the names of your foods and recipes go to', 'your photos go to'),
  ('privacyInPolish', 'app/src/commonMain/composeResources/values-pl-rPL/strings.xml', 'Twoje dane pozostają na urządzeniu, z wyjątkiem', 'Wszystkie Twoje dane pozostają na urządzeniu. Bez'),
 ],
 '15': [
  ('privacyInPolish', 'app/src/commonMain/composeResources/values-pl-rPL/strings.xml', 'Twoje dane pozostają na urządzeniu, z wyjątkiem', 'Wszystkie Twoje dane pozostają na urządzeniu. Bez'),
 ],
}
scenes = []
for names, path, old, new in G[sys.argv[1]]:
    s = open(path, encoding='utf8').read()
    n = len(old.findall(s)) if isinstance(old, re.Pattern) else s.count(old)
    if n != 1: sys.exit(f'{names}: {n} matches in {path}')
    s = old.sub(new, s) if isinstance(old, re.Pattern) else s.replace(old, new)
    open(path, 'w', encoding='utf8', newline='').write(s)
    scenes += names.split()
print(' '.join(scenes))
