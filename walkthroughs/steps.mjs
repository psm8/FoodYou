// What several scenes do in the same way, through the screens of the app.
import { icon, pause } from './phone.mjs'
import { PHOTO_SERVER } from './photo-server.mjs'

/** The first start, up to Home. The food databases stay off, so nothing real is asked. */
export async function firstStart(phone) {
  await phone.tap('Agree & Continue')
  await phone.tap('Skip')
  await phone.see('External services')
  await phone.tap('Continue')
  await phone.type('Profile name', 'Anna')
  await phone.tap('Continue')
  await phone.see('Set a daily goal')
}

/** The button has no description, so it is tapped where it is. A tap while Home still opens is lost. */
export async function openSettings(phone) {
  await phone.tapAt(1000, 212)
  if (!(await phone.isVisible('Personalization'))) await phone.tapAt(1000, 212)
  await phone.see('Personalization')
}

/** Opens one screen of the settings, from Home. */
export async function openSetting(phone, screen) {
  await openSettings(phone)
  await phone.tap(screen)
  // A tap while the settings still open is lost.
  for (let tries = 0; tries < 5; tries++) {
    if (!(await phone.isVisible('Switch profile', 500))) return
    await pause(500)
  }
  await phone.lookAgain()
  if (await phone.isVisible('Switch profile')) await phone.tap(screen)
}

export async function openStashes(phone) {
  await openSetting(phone, 'Stashes')
  await phone.see(icon('Add food'))
}

/** From a screen opened in the settings. */
export async function backToHome(phone) {
  await phone.back()
  // While something is still being saved, going back is ignored.
  if (!(await phone.isVisible('About')) && (await phone.isVisible(icon('Add food')))) await phone.back()
  await phone.see('About')
  await phone.back()
  await phone.see(icon('Scan barcode'))
}

/** Checks that the current meal on Home has this food. The card of the stashes, right below it, lists it too. */
export async function seeInCurrentMeal(phone, meal, ...foods) {
  await phone.seeBelow(meal, 'Current meal')
  for (const food of foods) {
    await phone.seeBelow(food, meal)
    await phone.seeBelow('Stashes', food)
  }
}

export async function setGoal(phone, goal) {
  await phone.tap('Set a daily goal')
  await phone.setAmount(goal)
  await phone.tap('Save')
}

/** Creates a food with these calories in 100 g and opens the question how much was bought. From the stashes. */
export async function createFood(phone, { name, kcal }) {
  await phone.tap(icon('Add food'))
  await phone.tap('Create product')
  await phone.type(/Name/, name)
  await phone.scrollTo('Energy')
  await phone.type('Energy', kcal)
  await phone.tap(icon('Create'))
  // The scenes only need the calories, not the proteins, fats and carbohydrates.
  await phone.tap('Skip for now')
  await phone.see(/^Lasts: |^How long will it last/)
}

/** Opens the question how much of a food made before was added. From the stashes. */
export async function addAgain(phone, name) {
  await phone.tap(icon('Add food'))
  await phone.tap('Your food')
  // A tap while the screen still opens is lost.
  if (!(await phone.isVisible(name))) await phone.tap('Your food')
  await phone.tap(name)
  await phone.see('Cancel')
}

/** Fills in the open question. Without a period the food lasts one meal. */
export async function buy(phone, { grams, lasts, meals = [] }) {
  await phone.setAmount(grams)
  if (lasts || meals.length) {
    if (await phone.isVisible(/^Lasts: /)) await phone.tap(/^Lasts: /)
    await phone.scrollTo('How long will it last?')
    if (lasts) await phone.tap(lasts)
    for (const meal of meals) {
      await phone.scrollTo(meal)
      await phone.tap(meal)
    }
  }
  await phone.tap('Add')
  await save(phone)
}

/** Saves a check or a purchase and waits for the stashes. The app takes no other step until it is saved. */
export async function save(phone) {
  await phone.tap('Save')
  await phone.see(icon('Add food'))
}

/** Creates foods and puts them in the stash. Starts and ends on Home. */
export async function fillStash(phone, ...foods) {
  await openStashes(phone)
  for (const food of foods) {
    await createFood(phone, food)
    await buy(phone, food)
  }
  await backToHome(phone)
}

export async function setUpPhotoServer(phone) {
  await phone.reaches(PHOTO_SERVER.address)
  await openSetting(phone, 'Privacy')
  await phone.scrollTo('Set up')
  await phone.tap('Set up')
  await phone.type('Server address', PHOTO_SERVER.address)
  await phone.type('Key', PHOTO_SERVER.key)
  await phone.tap('Save')
  await phone.see('Delete all photos')
  await backToHome(phone)
  await openCamera(phone)
  await phone.cameraClockStarted()
  await phone.back()
  await phone.see(icon('Scan barcode'))
}

/** From Home. */
async function openCamera(phone) {
  await phone.tap(icon('Photograph food on a scale'))
  await phone.see('Update without a photo')
  await phone.seePicture()
}

/** Takes a photo of the ham on the scale, from Home, and waits until it is read. */
export async function photographHam(phone) {
  await openCamera(phone)
  await phone.tap(icon('Photograph food on a scale'))
  // The camera of the emulator is slow.
  await phone.see('Ham', 60_000)
}
