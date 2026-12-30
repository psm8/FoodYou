// Throwaway: answers the open questions about the emulator.
import { mkdirSync, writeFileSync } from 'node:fs'
import { openApp, pause, shell, adb } from './phone.mjs'
import { PHOTO_SERVER, startPhotoServer } from './photo-server.mjs'
mkdirSync('out', { recursive: true })
const server = await startPhotoServer('out')
let n = 0
const shot = (name) => writeFileSync(`out/${String(++n).padStart(2, '0')}-${name}.png`, adb('exec-out', 'screencap', '-p'))
const dump = (name) => {
  for (const p of ['com.microsoft.playwright.androiddriver', 'com.microsoft.playwright.androiddriver.test']) shell(`am force-stop ${p}`)
  try { shell('uiautomator dump /sdcard/d.xml'); writeFileSync(`out/${name}.xml`, adb('exec-out', 'cat', '/sdcard/d.xml')) } catch (e) { console.log('dump failed', name, e.message.split('\n')[0]) }
}
const step = async (name, f) => { try { console.log('>', name); await f(); await pause(1200); shot(name) } catch (e) { console.log('FAILED', name, e.message.split('\n')[0]); shot('FAILED-' + name) } }
const phone = await openApp('2027-03-01T17:00:00')
const d = phone.device
shot('first'); console.log(shell('date'))
await step('welcome', () => phone.tap('Agree & Continue'))
await step('skip', () => phone.tap('Skip'))
await step('external', () => phone.tap(/^(Agree & )?Continue$/))
await step('profile', async () => { await d.fill({ clazz: 'android.widget.EditText' }, 'Anna'); await phone.tap('Continue'); await phone.see('Set a daily goal') })
const edit = (n) => ({ clazz: 'android.widget.EditText', hasDescendant: undefined })
const avatar = () => d.input.tap({ x: 1000, y: 212 })
await step('avatar', avatar)
await step('privacy', () => phone.tap('Privacy'))
await step('privacy-down', async () => { await d.input.swipe({ x: 540, y: 1900 }, [{ x: 540, y: 500 }], 20) })
await step('server', () => phone.tap('Set up'))
await step('address-tap', () => phone.tap('Server address'))
await step('address', async () => { shell(`input text ${PHOTO_SERVER.address}`) })
await step('key', async () => { await phone.tap('Key'); shell(`input text ${PHOTO_SERVER.key}`) })
await step('server-saved', async () => { await phone.tap('Save'); await phone.gone('Server address') })
await step('home', async () => { await d.input.press('Back'); await pause(800); await d.input.press('Back') })
await step('stashes', async () => { await avatar(); await phone.tap('Stashes') })
await step('add-food', () => phone.tap('Add food'))
await step('create-product', () => phone.tap('Create product'))
await step('name', async () => { await phone.tap(/^\*?\s*Name.*/); shell('input text Ham') })
await step('form-down', async () => { await d.input.swipe({ x: 540, y: 1900 }, [{ x: 540, y: 500 }], 20) })
await step('form-down2', async () => { await d.input.swipe({ x: 540, y: 1900 }, [{ x: 540, y: 500 }], 20) })
await d.close(); dump('product-form')
const { openApp: again } = await import('./phone.mjs')
// The camera, from Home with the server set up.
shell('am force-stop io.github.psm8.kcalibi; pm grant io.github.psm8.kcalibi android.permission.CAMERA')
shell('am start -W -n io.github.psm8.kcalibi/com.maksimowiczm.foodyou.MainActivity'); await pause(6000); shot('home-again')
dump('home')
shell('input tap 970 2180'); await pause(9000); shot('camera'); dump('camera')
server.show({ food: 'Ham', grams: 120 })
shell('input tap 540 2180'); await pause(9000); shot('photo')
server.received.photos.forEach((p, i) => writeFileSync(`out/received-${i}.jpg`, p))
console.log('photos received', server.received.photos.length)
process.exit(0)
