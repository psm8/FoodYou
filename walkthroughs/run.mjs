// Throwaway spike: one scene on the real app, driven from outside. node run.mjs [--film]
import { _android as android } from 'playwright-core'
import { execFileSync, spawn } from 'node:child_process'
import { mkdirSync, rmSync, writeFileSync } from 'node:fs'

const SERIAL = process.env.DEVICE // always one named device, never "the first one"
if (!/^emulator-\d+$/.test(SERIAL ?? '')) throw new Error('DEVICE must name an emulator')
const PKG = 'com.maksimowiczm.foodyou4'
const film = process.argv.includes('--film')
const adb = (...a) => execFileSync('adb', ['-s', SERIAL, ...a], { maxBuffer: 1 << 26 })
const t0 = Date.now()
const log = m => console.log(`${((Date.now() - t0) / 1000).toFixed(1)}s ${m}`)
const pause = ms => new Promise(r => setTimeout(r, ms))
mkdirSync('out', { recursive: true })
rmSync('out/scene.mp4', { force: true })

const device = (await android.devices()).find(d => d.serial() === SERIAL)
device.setDefaultTimeout(30000)
adb('shell', 'settings', 'put', 'system', 'show_touches', '1')
// The on-screen keyboard covers and moves the buttons.
adb('shell', 'settings', 'put', 'secure', 'show_ime_with_hard_keyboard', '0')
let recorder, filmStart, ok = false
const cues = []
const say = text => { if (film) cues.push({ at: Date.now() - filmStart, text }) }
const beat = ms => film ? pause(ms) : undefined
try {
  // Start the app fresh and go through the welcome screens.
  adb('shell', 'pm', 'clear', PKG)
  adb('shell', 'am', 'start', '-W', '-n', `${PKG}/com.maksimowiczm.foodyou.MainActivity`)
  // The first command also starts the test driver, which is slow on a new emulator.
  await device.wait({ text: 'Agree & Continue' }, { timeout: 120000 }); log('driver ready')
  await device.tap({ text: 'Agree & Continue' }); log('welcome')
  await device.tap({ text: 'Skip' }); log('no backup')
  await device.wait({ text: 'External services' })
  await device.tap({ text: /^(Agree & )?Continue$/ }); log('external services')
  await device.fill({ clazz: 'android.widget.EditText' }, 'Anna')
  await device.tap({ text: 'Continue' }); log('profile')
  await device.wait({ text: 'Set a daily goal' }); log('home')

  if (film) {
    recorder = spawn('adb', ['-s', SERIAL, 'shell', 'screenrecord', '--bit-rate', '6000000', '--time-limit', '60', '/sdcard/scene.mp4'])
    await pause(1500)
    filmStart = Date.now()
  }
  say('Home shows how many calories you have eaten today. Tap Set a daily goal.')
  await beat(4500)
  await device.tap({ text: 'Set a daily goal' })
  say('Type how many calories you want to stay under, and save.')
  await device.fill({ clazz: 'android.widget.EditText' }, '2000')
  await beat(3500)
  await device.tap({ text: 'Save' }); log('saved')
  await device.wait({ text: '0 of 2000 kcal' }, { timeout: 15000 })
  log('check passed: Home says "0 of 2000 kcal"')
  say('Home now counts today against your goal of 2000 calories.')
  await beat(4500)
  ok = true
} catch (e) {
  log(`SCENE FAILED: ${e.message.split('\n')[0]}`)
  writeFileSync(`out/fail-${Date.now()}.png`, adb('exec-out', 'screencap', '-p'))
}
if (recorder) {
  const closed = new Promise(r => recorder.on('close', r))
  adb('shell', 'pkill', '-INT', 'screenrecord')
  await closed
  if (ok) {
    adb('pull', '/sdcard/scene.mp4', 'out/scene.mp4')
    writeFileSync('out/cues.json', JSON.stringify(cues, null, 2))
  }
}
await device.close()
log(ok ? 'PASS' : 'FAIL')
process.exit(ok ? 0 : 1)
