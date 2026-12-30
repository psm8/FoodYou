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
await step('avatar', async () => { await d.input.tap({ x: 990, y: 210 }) })
await step('back', () => d.input.press('Back'))
await step('settings-privacy', async () => { await phone.tap('Privacy') })
await step('server', async () => { await d.scroll({ scrollable: true }, 'down', 1).catch(() => {}); await phone.tap('Set up') })
await step('address', async () => { shell(`input text ${PHOTO_SERVER.address}`) })
await d.close(); dump('photo-server-dialog')
process.exit(0)
