// The emulator a scene uses: it starts the app fresh, taps and types like a user, and films.
import { execFileSync, spawn } from 'node:child_process'
import { _android as android } from 'playwright-core'

const APP = 'io.github.psm8.kcalibi'
const DRIVER = 'com.microsoft.playwright.androiddriver'

// adb also reaches real phones, and a scene clears the data of the app.
const SERIAL = process.env.DEVICE ?? ''
if (!/^emulator-\d+$/.test(SERIAL)) throw new Error(`DEVICE must name an emulator, not "${SERIAL}"`)

export const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

const within = (ms, what, promise) =>
  Promise.race([
    promise,
    pause(ms).then(() => {
      throw new Error(`${what} took over ${ms / 1000} s`)
    }),
  ])

export const adb = (...args) =>
  execFileSync('adb', ['-s', SERIAL, ...args], { maxBuffer: 1 << 26, timeout: 60_000, killSignal: 'SIGKILL' })

const shell = (command) => adb('shell', command).toString()

/** Opens the app with no data at the given local time and connects the test driver. */
async function start(time) {
  shell(`pm clear ${APP}`)
  shell('settings put system show_touches 1')
  setClock(time)
  shell(`am start -W -n ${APP}/com.maksimowiczm.foodyou.MainActivity`)
  const device = (await within(20_000, 'finding the phone', android.devices())).find((it) => it.serial() === SERIAL)
  device.setDefaultTimeout(20_000)
  await within(75_000, 'starting the driver', device.wait({ text: 'Agree & Continue' }, { timeout: 70_000 }))
  return device
}

const setClock = (time) => shell(`cmd alarm set-timezone UTC; cmd alarm set-time ${Date.parse(`${time}Z`)}`)

/** Opening the app sometimes hangs, so the start is tried up to three times. A scene never is. */
export async function openApp(time) {
  for (let attempt = 1; ; attempt++) {
    try {
      return new Phone(await start(time))
    } catch (error) {
      console.log(`start ${attempt} of 3 failed: ${error.message.split('\n')[0]}`)
      if (attempt === 3) throw error
      for (const name of [DRIVER, `${DRIVER}.test`]) shell(`am force-stop ${name}`)
    }
  }
}

export class Phone {
  constructor(device) {
    this.device = device
  }

  see = (text, options) => this.device.wait(find(text), options)
  gone = (text) => this.device.wait(find(text), { state: 'gone' })
  tap = (text) => this.device.tap(find(text))
  screenshot = () => adb('exec-out', 'screencap', '-p')
  setClock = setClock
}

const find = (selector) => (typeof selector === 'string' || selector instanceof RegExp ? { text: selector } : selector)
export { shell, spawn }
