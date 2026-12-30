// The films: one per topic, made of its scenes in this order. The name identifies the film on YouTube, so it stays.
export const clips = {
  'daily-goal': {
    title: 'Your daily goal and Home',
    scenes: ['dailyGoal', 'earlierDaysKeepTheirGoal', 'nothingEatenForLunch', 'orderOfCards'],
  },
  'bought-food': {
    title: 'Food you bought',
    scenes: ['boughtFoodCounts', 'foodLastsAWeek', 'bigPurchaseAsks'],
  },
  meals: {
    title: 'Which meal food counts for',
    scenes: ['foodForItsMeal', 'snacksInOnePlace', 'loggedFoodCountsOnce'],
  },
  'plans-change': {
    title: 'When plans change',
    scenes: ['foodNotEaten', 'planChanges', 'aWeekLater'],
  },
  'check-by-hand': {
    title: 'Check what is left by hand',
    scenes: ['leftoversMoveOn', 'severalFoods', 'thrownAway', 'twoPacks', 'correctOnePack'],
  },
  'check-with-a-photo': {
    title: 'Check what is left with a photo',
    scenes: ['photoOfLeftovers', 'photoOfEatenFood', 'photoOfNewFood', 'packagingWeight'],
  },
  cooking: {
    title: 'Cook with food from the stash',
    scenes: ['dishFromTheStash'],
  },
  privacy: {
    title: 'First start and privacy',
    scenes: ['privacyOnFirstStart', 'privacyInSettings', 'privacyInGerman', 'privacyInPolish'],
  },
  about: {
    title: 'About Kcalibi, donations and crashes',
    scenes: ['about', 'donations', 'crashReport'],
  },
}
