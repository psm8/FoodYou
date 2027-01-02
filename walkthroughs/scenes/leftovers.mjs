// Saying what is really left, by hand and with a photo.
import { icon } from '../phone.mjs'
import {
  addAgain,
  backToHome,
  buy,
  fillStash,
  firstStart,
  openStashes,
  photographHam,
  save,
  seeInCurrentMeal,
  setUpPhotoServer,
} from '../steps.mjs'

const CHECK = "Update what's left"

/** Logged food has a time, assumed food does not. */
const LOGGED_AT = /\d\d:\d\d AM/

export const leftoversMoveOn = {
  title: 'Say what is left',
  at: '2027-03-01T07:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Pancakes', kcal: 200, grams: 1000, meals: ['Breakfast'] })
    await phone.comeBackAt('2027-03-03T09:00')
    await openStashes(phone)
  },
  perform: async ({ phone, say }) => {
    await say('You made a kilogram of pancakes on Monday. On Wednesday four hundred grams are left.')
    await phone.tap(CHECK)
    await phone.tap('Enter amount')
    await phone.setAmount(400)
    await phone.tap('Confirm')
    await phone.see('400 g left')
    await save(phone)
    await backToHome(phone)
    await say('The rest moves to the breakfast of today.')
    await seeInCurrentMeal(phone, 'Breakfast', 'Pancakes', '400 g')
    await say('What is gone is logged evenly for Monday and Tuesday: three hundred grams each.')
    await phone.scrollTo(/^2\n/)
    await phone.tap(/^2\n/)
    await phone.scrollTo('300 g')
    await phone.see(LOGGED_AT)
    // The day before has no pancakes, so the next ones are not those of Tuesday.
    await phone.tap(/^28\n/)
    await phone.gone('300 g')
    await phone.tap(/^1\n/)
    await phone.see('300 g')
    await phone.see(LOGGED_AT)
  },
}

export const severalFoods = {
  title: 'Check several foods in a row',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(
      phone,
      { name: 'Yoghurt', kcal: 100, grams: 150 },
      { name: 'Soup', kcal: 100, grams: 250 },
      { name: 'Bread', kcal: 200, grams: 350 },
    )
    await openStashes(phone)
  },
  perform: async ({ phone, say }) => {
    await say('Three foods count as eaten. Go through them without a photo.')
    await phone.tap(CHECK)
    await say('The yoghurt is unopened, and the soup is all gone.')
    await phone.see('Nothing eaten')
    await phone.tapInRow('All gone', 'Soup', 'Yoghurt')
    await phone.tap('Nothing eaten')
    await phone.see('2 foods checked')
    await save(phone)
    await say('The soup has left the stash. The yoghurt is still there, and so is the bread you did not check.')
    await phone.gone('Soup')
    await phone.see('150 g')
    await phone.see('350 g')
    await backToHome(phone)
    await say('The soup is logged as eaten. The yoghurt and the bread are still only assumed.')
    await phone.see('1100 kcal')
    await phone.see('including 850 kcal assumed eaten')
  },
}

export const thrownAway = {
  title: 'Take thrown away food out',
  at: '2027-03-01T12:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Salad', kcal: 100, grams: 300 })
    await phone.see('including 300 kcal assumed eaten')
    await openStashes(phone)
  },
  perform: async ({ phone, say }) => {
    await say('The salad went bad and you threw it away.')
    await phone.tap(CHECK)
    await phone.tap('All thrown away')
    await save(phone)
    await phone.see('No food in this stash')
    await backToHome(phone)
    await say('Lunch no longer counts it, and nothing is logged.')
    await phone.see('0 kcal')
  },
}

export const twoPacks = {
  title: 'One amount for several packs',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Cheese', kcal: 300, grams: 200 })
    await openStashes(phone)
    await addAgain(phone, 'Cheese')
    await buy(phone, { grams: 300 })
    await phone.see('300 g')
  },
  perform: async ({ phone, say }) => {
    await say('You have an older pack of cheese with two hundred grams and a newer one with three hundred.')
    await phone.see('200 g')
    await phone.tap(CHECK)
    await say('Together, two hundred and fifty grams are left.')
    await phone.tap('Enter amount')
    await phone.setAmount(250)
    await phone.tap('Confirm')
    await save(phone)
    await say('The older pack counts as eaten first. The newer one has two hundred and fifty grams.')
    await phone.see('250 g')
    await phone.gone('200 g')
  },
}

export const correctOnePack = {
  title: 'Correct one food in the stash',
  at: '2027-03-01T13:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Cheese', kcal: 300, grams: 200 })
    await openStashes(phone)
  },
  perform: async ({ phone, say }) => {
    await say('Fifty grams of cheese are missing. Correct the amount and say that they were eaten.')
    await phone.tap(icon('How much is left?'))
    await phone.setAmount(150)
    await phone.tap('Eaten')
    await phone.see('50 g will be added to your diary, to the meals since the last check')
    // No meal to choose.
    await phone.gone('Lunch')
    await phone.tap('Save')
    await phone.see('150 g')
    await backToHome(phone)
    await say('Fifty grams are logged for lunch.')
    await seeInCurrentMeal(phone, 'Lunch', '50 g')
    await say('Lunch is settled now, so the rest counts in the dinner of today.')
    await phone.see('including 450 kcal assumed eaten')
    await phone.scrollTo('Snacks')
    await phone.seeBelow(icon('Mark as not eaten'), 'Dinner')
    await phone.seeBelow('Snacks', icon('Mark as not eaten'))
  },
}

const withHam = (grams) => async (phone, server) => {
  await firstStart(phone)
  await fillStash(phone, { name: 'Ham', kcal: 100, grams })
  await setUpPhotoServer(phone)
  server.show({ food: 'Ham', grams: 120 })
}

export const photoOfLeftovers = {
  title: 'Check what is left with a photo',
  at: '2027-03-01T17:00',
  prepare: withHam(500),
  perform: async ({ phone, server, say }) => {
    await say('Your stash has five hundred grams of ham. Put what is left on the scale and take a photo.')
    await photographHam(phone)
    await say('The app read one hundred and twenty grams of ham, and takes them for what is left.')
    await phone.see('Home should have 500 g')
    await phone.tap('Save')
    await say('Three hundred and eighty grams are logged as eaten.')
    await phone.see('380 g')
    await phone.see('380 kcal')
    await openStashes(phone)
    await say('One hundred and twenty grams are left for the coming meals.')
    await phone.see('120 g')
    server.confirmed({ grams: 120, meaning: 'left' })
  },
}

export const photoOfEatenFood = {
  title: 'Log what you eat with a photo',
  at: '2027-03-01T17:00',
  prepare: withHam(500),
  perform: async ({ phone, server, say }) => {
    await say('A photo can also show what you are about to eat.')
    await photographHam(phone)
    await say('Say that this much was eaten.')
    await phone.scrollTo('This much was eaten')
    await phone.tap('This much was eaten')
    await phone.tap('Save')
    await say('One hundred and twenty grams are in the diary.')
    await phone.see('120 g')
    await openStashes(phone)
    await say('The stash has the other three hundred and eighty.')
    await phone.see('380 g')
    server.confirmed({ grams: 120, meaning: 'eaten' })
  },
}

export const photoOfNewFood = {
  title: 'Add a new pack with a photo',
  at: '2027-03-01T17:00',
  prepare: withHam(100),
  perform: async ({ phone, say }) => {
    await say('You have one hundred grams of ham and bought more. Weigh the new pack.')
    await photographHam(phone)
    await say('It is more than the stash has. Choose add as new.')
    await phone.see('This is more than there should be.')
    await phone.scrollTo('Add as new')
    await phone.tap('Add as new')
    await phone.tap('Save')
    await say('Nothing was logged. Both packs are assumed eaten.')
    await phone.see('220 kcal')
    await phone.see('including 220 kcal assumed eaten')
    await openStashes(phone)
    await say('The stash has both.')
    await phone.see('100 g')
    await phone.see('120 g')
  },
}

export const packagingWeight = {
  title: 'Subtract the packaging',
  at: '2027-03-01T17:00',
  prepare: async (phone, server) => {
    await withHam(500)(phone, server)
    server.show({ food: 'Ham', grams: 120, packaging: true })
  },
  perform: async ({ phone, say }) => {
    await say('This time the ham is still in its pack. The app warns that the weight may include it.')
    await photographHam(phone)
    await phone.see('The weight may include packaging.')
    await say('Enter what the empty pack weighs.')
    await phone.tap('Enter the packaging weight')
    await phone.setAmount(12)
    await phone.tap('Save')
    await say('One hundred and eight grams are ham, and twelve grams of packaging were subtracted.')
    await phone.see('108 g. 12 g of packaging was subtracted.')
    await phone.tap('Save')
    await phone.see(icon('Scan barcode'))
    await say('The app remembers it. The next photo needs no answer.')
    await photographHam(phone)
    await phone.see('108 g. 12 g of packaging was subtracted.')
  },
}
