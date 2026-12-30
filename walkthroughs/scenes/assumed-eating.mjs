// Food in the stash counts as eaten by itself. The day of every scene starts on Monday, 1 March 2027.
import { writeFileSync } from 'node:fs'
import { icon } from '../phone.mjs'
import { addAgain, backToHome, buy, createFood, fillStash, firstStart, openSettings, openStashes } from '../steps.mjs'

const ASSUMED = 'Assumed eaten'
const NOT_EATEN = icon('Mark as not eaten')

export const boughtFoodCounts = {
  title: 'Bought food counts as eaten',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await openStashes(phone)
  },
  perform: async ({ phone, say }) => {
    await say('It is five in the afternoon and you bought a salad. Add it to your stash.')
    await createFood(phone, { name: 'Salad', kcal: 100 })
    await say('Three hundred grams, for one meal.')
    await phone.see('Lasts: One meal')
    await buy(phone, { grams: 300 })
    await say('The stash marks it as assumed eaten.')
    await phone.see(ASSUMED)
    await backToHome(phone)
    await say('Home counts it in the current meal, dinner. You logged nothing.')
    await phone.see('including 300 kcal assumed eaten')
    await phone.seeBelow('Salad', 'Dinner')
    await phone.see('300 g')
  },
}

export const foodLastsAWeek = {
  title: 'Spread food over the days it lasts',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await openStashes(phone)
    await createFood(phone, { name: 'Meat', kcal: 200 })
  },
  perform: async ({ phone, say }) => {
    await say('Seven hundred grams of meat will last a week, and you eat it for dinner.')
    await buy(phone, { grams: 700, lasts: 'A week', meals: ['Dinner'] })
    await backToHome(phone)
    await say('Tonight counts one of seven dinners: one hundred grams.')
    await phone.seeBelow('Meat', 'Dinner')
    await phone.see('100 g')
    await say('The dinner on Sunday, the last of the seven, counts the same.')
    await phone.comeBackAt('2027-03-07T17:00')
    await phone.see('100 g')
  },
}

export const bigPurchaseAsks = {
  title: 'The app asks how long a big purchase lasts',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await openStashes(phone)
    await createFood(phone, { name: 'Rice', kcal: 350 })
  },
  perform: async ({ phone, say }) => {
    await say('Five kilograms of rice are more than anyone eats in a day, so the app asks how long it will last.')
    await phone.setAmount(5000)
    await phone.see('How long will it last?')
    await say('Choose three months.')
    await phone.tap('3 months')
    await phone.tap('Add')
    await phone.tap('Save')
    await say('Buy rice again, and the app remembers your answer.')
    await addAgain(phone, 'Rice')
    await phone.see('Lasts: 3 months')
  },
}

export const foodForItsMeal = {
  title: 'Keep food to its meal',
  at: '2027-03-01T18:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await openStashes(phone)
    await createFood(phone, { name: 'Pancakes', kcal: 200 })
  },
  perform: async ({ phone, say }) => {
    await say('You eat pancakes only for breakfast. Say so when you add them.')
    await buy(phone, { grams: 250, meals: ['Breakfast'] })
    await backToHome(phone)
    await say('It is evening, but they count in the breakfast of today and not in dinner.')
    await phone.see('including 500 kcal assumed eaten')
    // The stash on Home names the pancakes too, but only a meal has this button.
    await phone.scrollTo('Lunch')
    await phone.seeBelow(NOT_EATEN, 'Breakfast')
    await phone.seeBelow('Lunch', NOT_EATEN)
  },
}

export const snacksInOnePlace = {
  title: 'Choose where other food goes',
  at: '2027-03-01T12:00',
  prepare: firstStart,
  perform: async ({ phone, say }) => {
    await say('Food you have not tied to a meal goes by the time of day. In the personalization you can choose Snacks instead.')
    await openSettings(phone)
    await phone.tap('Personalization')
    await phone.scrollTo('Food for any meal')
    await phone.tap('Food for any meal')
    await phone.tap('Snacks')
    await phone.gone('Meals by time of day')
    await backToHome(phone)
    await say('Now add crisps at noon.')
    await fillStash(phone, { name: 'Crisps', kcal: 500, grams: 100 })
    await say('They count in the snacks of today, not in lunch.')
    await phone.scrollTo(NOT_EATEN)
    await phone.seeBelow(NOT_EATEN, 'Snacks')
  },
}

export const foodNotEaten = {
  title: 'Say that you did not eat something',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Meat', kcal: 200, grams: 600, lasts: '3 days', meals: ['Dinner'] })
  },
  perform: async ({ phone, say }) => {
    await say('Six hundred grams of meat last three dinners, so tonight counts two hundred.')
    await phone.see('200 g')
    await say('You did not eat it? One tap is enough.')
    await phone.tap(NOT_EATEN)
    await phone.see('Not eaten. Moved to later meals.')
    await phone.gone('200 g')
    await say('That was a mistake? Undo brings it back.')
    await phone.tap('Undo')
    await phone.see('200 g')
    await phone.tap(NOT_EATEN)
    await phone.gone('200 g')
    await say('Tomorrow the two dinners that are left count three hundred grams each.')
    await phone.comeBackAt('2027-03-02T17:00')
    await phone.see('300 g')
  },
}

export const loggedFoodCountsOnce = {
  title: 'Log it yourself and nothing counts twice',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Soup', kcal: 100, grams: 500 })
    await openStashes(phone)
  },
  perform: async ({ phone, say }) => {
    await say('Five hundred grams of soup count as eaten tonight. Log two hundred of them yourself.')
    await phone.tap('Soup')
    await phone.setAmount(200)
    await phone.tap('Eat')
    await phone.see('300 g')
    await backToHome(phone)
    await say('The day still has five hundred calories: two hundred logged and three hundred assumed.')
    await phone.see('500 kcal')
    await phone.see('including 300 kcal assumed eaten')
  },
}

export const aWeekLater = {
  title: 'After a week, assumed food becomes a diary entry',
  at: '2027-03-01T12:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Salad', kcal: 100, grams: 300 })
  },
  perform: async ({ phone, say }) => {
    await say('On the first of March a salad counts as eaten for lunch.')
    await phone.see(ASSUMED)
    await phone.seeBelow('Salad', 'Lunch')
    await say('Seven days pass, and you open the app on the ninth. The salad is no longer in the stash.')
    await phone.comeBackAt('2027-03-09T12:00')
    await openStashes(phone)
    await phone.see('No food in this stash')
    await backToHome(phone)
    await say('Go back to the first of March: the salad is now an ordinary entry in the diary.')
    await phone.scrollTo(/^9\n/)
    await phone.scrollDaysTo(/^1\n/)
    await phone.tap(/^1\n/)
    writeFileSync('walkthroughs/out/salad-1.png', phone.screenshot())
    await new Promise((r) => setTimeout(r, 5000))
    writeFileSync('walkthroughs/out/salad-2.png', phone.screenshot())
    await phone.scrollTo('Salad')
    await phone.see('300 g')
    await phone.gone(ASSUMED)
  },
}

export const planChanges = {
  title: 'Change how long food lasts',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Rice', kcal: 350, grams: 900, lasts: '3 days', meals: ['Dinner'] })
    await phone.see('300 g')
    await phone.comeBackAt('2027-03-02T17:00')
    await openStashes(phone)
  },
  perform: async ({ phone, say }) => {
    await say('Nine hundred grams of rice were planned for three dinners. After the first one, make the rest last a week.')
    await phone.tap('Change how long it lasts')
    await phone.tap('A week')
    await phone.tap('Save')
    await backToHome(phone)
    await say('The six hundred grams that are left are now spread over seven dinners.')
    await phone.see(/^85\.7\d* g$/)
    await say('The dinner of yesterday stays as it was.')
    await phone.scrollTo(/^1\n/)
    await phone.tap(/^1\n/)
    await phone.scrollTo('300 g')
  },
}
