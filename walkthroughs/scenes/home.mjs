// The daily goal and the cards on Home.
import { icon } from '../phone.mjs'
import { backToHome, fillStash, firstStart, openSetting, seeInCurrentMeal, setGoal } from '../steps.mjs'

export const dailyGoal = {
  title: 'Set a daily goal',
  at: '2027-03-01T17:00',
  prepare: firstStart,
  perform: async ({ phone, say }) => {
    await say('Home shows the calories of the day. Set how many you want to stay under.')
    await setGoal(phone, 2000)
    await say('Home now counts today against your goal of two thousand.')
    await phone.see('0 of 2000 kcal')
    await say('Shopping counts too. Everything you just bought is assumed eaten.')
    await fillStash(phone, { name: 'Pizza', kcal: 250, grams: 1000, lasts: 'One meal' })
    await phone.see('2500 of 2000 kcal')
    await phone.see('Exceeded by 500 calories')
    await phone.see('including 2500 kcal assumed eaten')
  },
}

export const earlierDaysKeepTheirGoal = {
  title: 'Earlier days keep their goal',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await setGoal(phone, 2200)
    await phone.see('0 of 2200 kcal')
    await phone.comeBackAt('2027-03-02T17:00')
  },
  perform: async ({ phone, say }) => {
    await say('Yesterday your goal was two thousand two hundred. Lower it today.')
    await phone.tap(icon('Change the daily goal'))
    await phone.setAmount(2000)
    await phone.tap('Save')
    await phone.see('0 of 2000 kcal')
    await say('Yesterday keeps the goal it had.')
    await phone.scrollTo(/^1\n/)
    await phone.tap(/^1\n/)
    await phone.see('0 of 2200 kcal')
  },
}

export const nothingEatenForLunch = {
  title: 'Skip a whole meal',
  at: '2027-03-01T12:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Soup', kcal: 100, grams: 250 }, { name: 'Bread', kcal: 200, grams: 100 })
  },
  perform: async ({ phone, say }) => {
    await say('The current meal is lunch, with two foods the app assumes you eat.')
    await seeInCurrentMeal(phone, 'Lunch', 'Soup', 'Bread')
    await say('You skipped lunch? One tap says that you ate none of it.')
    await phone.tap('Mark all assumed food as not eaten')
    await phone.see('Not eaten. Moved to later meals.')
    // Only the card of the stashes still lists them.
    await phone.seeBelow('Soup', 'Stashes')
    await phone.seeBelow('Bread', 'Stashes')
    await say('At dinner both are back.')
    await phone.comeBackAt('2027-03-01T17:00')
    await seeInCurrentMeal(phone, 'Dinner', 'Soup', 'Bread')
  },
}

export const orderOfCards = {
  title: 'Order the cards on Home',
  at: '2027-03-01T17:00',
  prepare: firstStart,
  perform: async ({ phone, say }) => {
    await say('Home starts with your goal, then the current meal.')
    await phone.seeBelow('Current meal', 'Daily goal')
    await say('Do you want the meal first? Move the goal down in the personalization.')
    await openSetting(phone, 'Personalization')
    await phone.scrollTo(icon('Move down Daily goal'))
    await phone.tap(icon('Move down Daily goal'))
    await backToHome(phone)
    await say('Now the current meal is on top.')
    await phone.seeBelow('Daily goal', 'Current meal')
  },
}
