// A cooked dish takes its ingredients out of the stash.
import { icon } from '../phone.mjs'
import { fillStash, firstStart, openStashes } from '../steps.mjs'

/** Creates a recipe of one food from the stash. Starts on Home and ends on the page of the recipe. */
async function createRecipe(phone, name, ingredient, grams) {
  await phone.tap(icon('Search'))
  await phone.tap(icon('Create'))
  await phone.tap('Recipe')
  await phone.type(/^Name/, name)
  await phone.scrollTo('Add ingredient')
  await phone.tap('Add ingredient')
  await phone.type('Search ingredients', ingredient)
  await phone.device.input.press('Enter')
  await phone.tap({ clazz: 'android.widget.TextView', text: ingredient })
  await phone.setAmount(grams)
  await phone.tap('Add')
  await phone.tap(icon('Save'))
  await phone.see(icon('Add to stash'))
}

export const dishFromTheStash = {
  title: 'Cook with food from the stash',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    await fillStash(phone, { name: 'Pasta', kcal: 350, grams: 1200, lasts: 'A week' })
    await createRecipe(phone, 'Pasta bake', 'Pasta', 500)
  },
  perform: async ({ phone, say }) => {
    await say('You cooked a pasta bake with half a kilogram of pasta. Put it in the stash.')
    await phone.tap(icon('Add to stash'))
    await phone.setAmount(500)
    await say('The app offers to take the pasta out, because it is in the dish now.')
    await phone.see('Take out the ingredients used (Home)')
    await phone.see('Pasta: 500 g')
    await phone.tap('Add')
    await phone.back()
    await phone.back()
    await openStashes(phone)
    await say('The stash has the dish, and seven hundred of the twelve hundred grams of pasta.')
    await phone.see('Pasta bake')
    await phone.see('700 g')
  },
}
