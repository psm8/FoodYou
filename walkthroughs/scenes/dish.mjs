// A cooked dish takes its ingredients out of the stash.
import { icon } from '../phone.mjs'
import { addAgain, backToHome, fillStash, firstStart, openStashes, save } from '../steps.mjs'

/** Creates a recipe of one food from the stash, from Home. */
async function createRecipe(phone, name, ingredient, grams) {
  await phone.tap(icon('Search'))
  await phone.tap(icon('Create'))
  await phone.tap('Recipe')
  await phone.type(/^Name/, name)
  await phone.scrollTo('Add ingredient')
  await phone.tap('Add ingredient')
  await phone.type('Search ingredients', ingredient)
  await phone.press('Enter')
  await phone.tap({ clazz: 'android.widget.TextView', text: ingredient })
  await phone.setAmount(grams)
  await phone.tap('Add')
  await phone.tap(icon('Save'))
  await phone.see('Take from')
}

export const dishFromTheStash = {
  title: 'Cook with food from the stash',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Pasta', kcal: 350, grams: 1200, lasts: 'A week', meals: ['Dinner'] })
    await createRecipe(phone, 'Pasta bake', 'Pasta', 500)
    await phone.comeBackAt('2027-03-01T17:30')
    await openStashes(phone)
  },
  perform: async ({ phone, say }) => {
    await say('You cooked a pasta bake with half a kilogram of pasta. Put it in the stash.')
    await addAgain(phone, 'Pasta bake')
    await phone.tap('1 x Serving (500 g)')
    await say('The app offers to take the pasta out, because it is in the dish now.')
    await phone.see('Take out the ingredients used (Home)')
    await phone.see('Pasta: 500 g')
    await phone.tap('Add')
    await save(phone)
    await say('The stash has the dish, and seven hundred of the twelve hundred grams of pasta.')
    await phone.see('Pasta bake')
    await phone.see('700 g')
    await backToHome(phone)
    await say('Nothing was logged. The dish and the pasta of today are only assumed.')
    await phone.see('2100 kcal')
    await phone.see('including 2100 kcal assumed eaten')
  },
}
