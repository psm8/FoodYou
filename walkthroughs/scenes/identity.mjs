// Which app this is, whom it credits and what it says about privacy.
import { icon } from '../phone.mjs'
import { firstStart, openSetting, openSettings } from '../steps.mjs'

const ORIGINAL = 'Based on Food You by Mateusz Maksimowicz'
/** The whole claims, so that a promise the app does not keep cannot replace them. */
const DATABASES = /stays on your device, except for requests to food databases/
const PHOTO_SERVER = /If you set up a photo server, your photos, the names of your foods and recipes, and products from your shop receipts go to that server and to an AI provider/

const PRIVACY_POLICY = 'https://github.com/psm8/kcalibi/blob/main/docs/docs/privacy-policy.md'

export const about = {
  title: 'What Kcalibi is based on',
  at: '2027-03-01T17:00',
  prepare: firstStart,
  perform: async ({ phone, say }) => {
    await say('Open About to see which app this is and who made what.')
    await openSetting(phone, 'About')
    await phone.see('Kcalibi')
    await phone.tap('Special thanks to')
    await phone.scrollTo('mikropsoft')
    await phone.back()
    await say('Kcalibi is a personal project, mostly written with AI, without warranty and not connected to the author of Food You.')
    await phone.see(/^Kcalibi is a personal project, mostly written with AI\. .*without warranty.*not connected to or endorsed by/)
    await say('It is based on Food You by Mateusz Maksimowicz. The credit leads there.')
    await phone.tapOpens(ORIGINAL, 'https://github.com/maksimowiczm/FoodYou')
    await phone.back()
    await say('The license is one tap away too.')
    await phone.tapOpens('GPL-3.0 license', 'https://www.gnu.org/licenses/gpl-3.0.html')
  },
}

export const donations = {
  title: 'Who gets a donation',
  at: '2027-03-01T17:00',
  prepare: firstStart,
  perform: async ({ phone, say }) => {
    await say('A donation goes to the author of Food You, and the settings say so.')
    await openSettings(phone)
    await phone.see('Support the author of Food You')
    await phone.tap('Sponsor')
    await phone.tapOpens('ko-fi.com/maksimowiczm', 'https://ko-fi.com/maksimowiczm/5')
  },
}

export const crashReport = {
  title: 'Report a crash',
  at: '2027-03-01T17:00',
  prepare: async (phone) => {
    await firstStart(phone)
    phone.openCrashReport('Invented error for this video')
  },
  perform: async ({ phone, say }) => {
    await say('If the app ever crashes, it shows what went wrong.')
    await phone.see('Oops! Something went wrong')
    await phone.see(/Invented error for this video/)
    await say('Copy and report opens the issues of this project.')
    await phone.tapOpens('Copy & report', 'https://github.com/psm8/kcalibi/issues')
  },
}

export const privacyOnFirstStart = {
  title: 'Where your data goes',
  at: '2027-03-01T17:00',
  perform: async ({ phone, say }) => {
    await say('Before you start, the app tells you where your data goes: food searches go to food databases.')
    await phone.see(DATABASES)
    await say('Only when you set up a photo server, photos, food names and products from shop receipts go to that server and an AI provider.')
    await phone.see(PHOTO_SERVER)
    await say('The privacy policy has the details.')
    await phone.tapOpens('Privacy policy', PRIVACY_POLICY)
  },
}

export const privacyInSettings = {
  title: 'Read again where your data goes',
  at: '2027-03-01T17:00',
  prepare: firstStart,
  perform: async ({ phone, say }) => {
    await say('The privacy settings say where your data goes, like the first start.')
    await openSetting(phone, 'Privacy')
    await phone.see(DATABASES)
    await phone.see(PHOTO_SERVER)
    await say('The privacy policy is here too.')
    await phone.tapOpens('Privacy policy', PRIVACY_POLICY)
  },
}

export const privacyInGerman = {
  title: 'New texts in English on a German phone',
  at: '2027-03-01T17:00',
  language: 'de-DE',
  perform: async ({ phone, say }) => {
    await say('On a German phone the app is German. Where a new text has no translation yet, it is English.')
    await phone.see('Bevor du loslegst')
    await phone.see(/food databases/)
  },
}

export const privacyInPolish = {
  title: 'New texts in Polish',
  at: '2027-03-01T17:00',
  language: 'pl-PL',
  perform: async ({ phone, say }) => {
    await say('On a Polish phone the new texts are Polish too.')
    await phone.see('Zanim zaczniesz')
    await phone.see(/pozostają na urządzeniu, z wyjątkiem zapytań do baz żywności/)
    await phone.see(/zdjęcia, nazwy produktów i przepisów oraz produkty z paragonów trafią na ten serwer i do dostawcy AI/)
  },
}
