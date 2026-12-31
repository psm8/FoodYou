// The emulator a scene uses: starts the app fresh, taps and types like a user, and films.
import { execFileSync, spawn } from 'node:child_process'
import { _android as android } from 'playwright-core'

const APP = 'io.github.psm8.kcalibi'
const DRIVER = 'com.microsoft.playwright.androiddriver'
const FILM = '/sdcard/scene.mp4'

// adb also reaches real phones, and a scene clears the data of the app.
const SERIAL = process.env.DEVICE ?? ''
if (!/^emulator-\d+$/.test(SERIAL)) throw new Error(`DEVICE must name an emulator, not "${SERIAL}"`)
// The driver sends commands to every connected device to list them.
const others = execFileSync('adb', ['devices']).toString().match(/^\S+(?=\t)/gm)?.filter((it) => it !== SERIAL) ?? []
if (others.length) throw new Error(`disconnect ${others.join(', ')}: only the emulator may be connected`)

export const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

const within = (ms, what, promise) =>
  Promise.race([
    promise,
    pause(ms).then(() => {
      throw new Error(`${what} took over ${ms / 1000} s`)
    }),
  ])

// Screenshots and logs are bigger than the default limit. A hanging adb ignores a normal end.
const adb = (...args) =>
  execFileSync('adb', ['-s', SERIAL, ...args], { maxBuffer: 1 << 26, timeout: 60_000, killSignal: 'SIGKILL' })

const shell = (command) => adb('shell', command).toString()

const open = () => shell(`am start -W -n ${APP}/com.maksimowiczm.foodyou.MainActivity`)

/** Opens the app with no data at the given UTC time and connects the test driver. */
async function start(time, language) {
  shell(`pm clear ${APP} && pm grant ${APP} android.permission.CAMERA`)
  shell(`cmd locale set-app-locales ${APP} --locales ${language} && settings put system show_touches 1`)
  setClock(time)
  open()
  const device = await connect()
  // Clearing the data also resets the language, sometimes only after it was set here.
  if (!shell(`cmd locale get-app-locales ${APP}`).includes(language)) {
    await device.close()
    throw new Error(`the app is not in ${language}`)
  }
  return device
}

async function connect() {
  const device = (await within(20_000, 'finding the phone', android.devices())).find((it) => it.serial() === SERIAL)
  device.setDefaultTimeout(20_000)
  try {
    await within(75_000, 'starting the driver', device.wait({ pkg: APP }, { timeout: 70_000 }))
  } catch (error) {
    // Playwright keeps the phone with its broken driver until it is closed, and no later try could work.
    await within(10_000, 'closing the phone', device.close()).catch(() => {})
    throw error
  }
  return device
}

const setClock = (time) => shell(`cmd alarm set-timezone UTC && cmd alarm set-time ${Date.parse(`${time}Z`)}`)

/** Opening the app sometimes hangs, so the start is tried up to three times. A scene never is. */
export async function openApp(time, language = 'en-US') {
  for (let attempt = 1; ; attempt++) {
    try {
      return new Phone(await start(time, language))
    } catch (error) {
      console.log(`start ${attempt} of 3 failed: ${error.message.split('\n')[0]}`)
      if (attempt === 3) throw error
      stopDriver()
    }
  }
}

const stopDriver = () => shell(`am force-stop ${DRIVER}; am force-stop ${DRIVER}.test`)

/** Finds a button that shows only an icon by its description. */
export const icon = (description) => ({ desc: description })

/** The driver matches a pattern with the whole text, so the rest of the text is added to it. */
const find = (what) => {
  if (what instanceof RegExp) return { text: new RegExp(`[\\s\\S]*(?:${what.source})[\\s\\S]*`) }
  return typeof what === 'string' ? { text: what } : what
}

const isTimeout = (error) => /Timeout|Timed out/.test(error.message)

const name = (what) => String(what.desc ?? what)

const EDITED = { clazz: 'android.widget.EditText', focused: true }

export class Phone {
  constructor(device) {
    this.device = device
  }

  /** After a change of the screen the driver can miss what is there, so a new one looks as well. */
  async see(what, timeout = 20_000) {
    try {
      return await this.#wait(what, timeout / 2)
    } catch (error) {
      if (!isTimeout(error)) throw error
    }
    await this.lookAgain()
    return this.#wait(what, timeout / 2)
  }

  #wait = (what, timeout) => this.device.wait(find(what), { timeout })

  /**
   * The driver cannot wait for something to go away. One that misses what is there, or hangs, finds nothing either, so
   * a new one looks and has to find the app afterwards.
   */
  async gone(what) {
    await this.lookAgain()
    for (let tries = 0; await this.isVisible(what); tries++) {
      if (tries === 10) throw new Error(`still on the screen: ${name(what)}`)
      await pause(500)
    }
    await this.#wait({ pkg: APP }, 4_000)
  }

  /** A button that moves in the moment it is tapped was not tapped yet, so it is looked for again. */
  async tap(what) {
    await this.see(what)
    for (let tries = 1; ; tries++) {
      try {
        return await this.device.tap(find(what))
      } catch (error) {
        if (tries === 5 || !error.message.includes('StaleObjectException')) throw error
        if (tries === 3) await this.lookAgain()
        await pause(300)
      }
    }
  }

  press = (key) => this.device.input.press(key)

  back = () => this.press('Back')

  tapAt = (x, y) => this.device.input.tap({ x, y })

  /** A tap while the screen still opens, scrolls or saves is lost, so it is done once more when nothing came of it. */
  async doUntil(act, isDone) {
    await act()
    if (await isDone()) return
    await this.lookAgain()
    if (await isDone()) return
    console.log('     doing it again')
    await act()
  }

  /** Types into the field with this label. */
  async type(label, text) {
    await this.doUntil(
      () => this.tap(label),
      () => this.isVisible(EDITED),
    )
    await this.see(EDITED)
    this.#typeText(text)
  }

  /** Replaces the amount in the open dialog, which has one field. */
  async setAmount(amount) {
    await this.tap({ clazz: 'android.widget.EditText' })
    await this.see(EDITED)
    shell('input keycombination 113 29') // Ctrl+A
    this.#typeText(amount)
  }

  #typeText = (text) => shell(`input text '${String(text).replaceAll(' ', '%s')}'`)

  /** Home has so much on it that the driver can need seconds to read it. */
  async isVisible(what, timeout = 4_000) {
    return this.#wait(what, timeout).then(
      () => true,
      (error) => {
        if (isTimeout(error)) return false
        throw error
      },
    )
  }

  async scrollTo(what) {
    for (let swipes = 0; !(await this.isVisible(what)); swipes++) {
      if (swipes === 12) throw new Error(`not found after scrolling: ${name(what)}`)
      if (swipes % 3 === 2) {
        await this.lookAgain()
        continue
      }
      await this.device.input.swipe({ x: 540, y: 1700 }, [{ x: 540, y: 900 }], 25)
    }
  }

  /** Looks at the screen with a new driver. */
  async lookAgain() {
    console.log('     looking again with a new driver')
    await this.close()
    stopDriver()
    this.device = await connect()
  }

  /** Checks that one text is further down the screen than another. */
  async seeBelow(what, above) {
    await this.see(above)
    await this.see(what)
    const [upper, lower] = [await this.#top(above), await this.#top(what)]
    if (lower <= upper) throw new Error(`${name(what)} is not below ${name(above)}`)
  }

  async #bounds(what) {
    await this.see(what)
    return (await this.device.info(find(what))).bounds
  }

  #top = async (what) => (await this.#bounds(what)).y

  /**
   * Taps a button that every row of a list has, in the given row. The driver only finds the one in the first row,
   * and the others are as far from the name of their row.
   */
  async tapInRow(button, row, firstRow) {
    const { x, y, width, height } = await this.#bounds(button)
    const down = (await this.#top(row)) - (await this.#top(firstRow))
    await this.tapAt(Math.round(x + width / 2), Math.round(y + height / 2 + down))
  }

  /** Swipes the calendar back until it shows this day. */
  async scrollDaysTo(day) {
    for (let swipes = 0; !(await this.isVisible(day)); swipes++) {
      if (swipes === 5) throw new Error(`the calendar does not show ${day}`)
      const y = (await this.#bounds(/^\d+\n/)).y + 50
      await this.device.input.swipe({ x: 250, y }, [{ x: 800, y }], 25)
    }
  }

  /** Moves the clock and opens the app again, as a user who comes back later. */
  async comeBackAt(time) {
    shell(`am force-stop ${APP}`)
    setClock(time)
    open()
    await this.see('Kcalibi')
  }

  /** The crash screen, without a crash: only the root user of the emulator can open it. */
  openCrashReport = (report) =>
    shell(`am start -W -n ${APP}/com.maksimowiczm.foodyou.CrashReportActivity --es report '${report}'`)

  /** Taps a link and checks that it opens this address. Without its data, the browser has no pages from before. */
  async tapOpens(what, address) {
    // Without the permission Chrome covers the page with a question about notifications.
    shell('pm clear com.android.chrome && pm grant com.android.chrome android.permission.POST_NOTIFICATIONS')
    // For the film: the certificates of real pages are not valid yet or no longer at the time of the scene.
    if (this.isFilming) setClock(new Date().toISOString().slice(0, 16))
    await this.tap(what)
    let pages = []
    for (let tries = 0; tries < 20; tries++) {
      pages = shell('dumpsys activity activities; dumpsys activity recents').match(/dat=https:\S+/g) ?? []
      if (pages.includes(`dat=${address}`)) {
        // For the film. The page itself is not checked, so no scene depends on another site.
        if (this.isFilming) await pause(12_000)
        return
      }
      await pause(500)
    }
    throw new Error(`${address} was not opened, but ${[...new Set(pages)].join(', ') || 'nothing'}`)
  }

  log = () => adb('logcat', '-d', '-t', '4000')

  screenshot = () => adb('exec-out', 'screencap', '-p')

  /**
   * Waits until the phone reaches the host of this address. After its clock was moved the emulator sometimes has no
   * network, and gets it back only when the network is started again.
   */
  async reaches(address) {
    const ping = `ping -c 1 -W 1 ${new URL(address).hostname} >/dev/null && echo reached; true`
    for (let tries = 0; !shell(ping).includes('reached'); tries++) {
      if (tries === 30) throw new Error(`the phone does not reach ${address}`)
      if (tries % 10 === 9) {
        console.log(`     starting the network again, routes: ${shell('ip route').trim() || 'none'}`)
        shell('svc wifi disable; svc data disable; sleep 1; svc wifi enable; svc data enable')
      }
      await pause(1_000)
    }
  }

  /**
   * The clock of the emulator's camera starts below zero, and Android drops every photo from before zero, so the app
   * waits for it forever. The preview has to be open: its messages have that time.
   */
  async cameraClockStarted() {
    shell('logcat -c')
    for (let tries = 0; ; tries++) {
      const times = shell('logcat -d -s Camera3-Stream:E').match(/(?<=: )timestamp -?\d+/g) ?? []
      if (times.length && !times.at(-1).includes('-')) return
      if (tries === 600) throw new Error(`the clock of the camera is at ${times.at(-1) ?? 'no time'}`)
      await pause(1_000)
    }
  }

  /** Waits until the camera shows something. A black screen makes a much smaller file. */
  async seePicture() {
    for (let tries = 0; this.screenshot().length < 200_000; tries++) {
      if (tries === 30) throw new Error('the camera shows nothing')
      await pause(1_000)
    }
  }

  /** Everything on the screen, for a scene that failed. Ends the driver, which cannot run beside it. */
  describeScreen() {
    stopDriver()
    shell('rm -f /sdcard/screen.xml; uiautomator dump /sdcard/screen.xml')
    return [...adb('exec-out', 'cat', '/sdcard/screen.xml').toString().matchAll(/ text="([^"]*)".*? content-desc="([^"]*)"/g)]
      .map(([, text, description]) => text || (description && `[${description}]`))
      .filter(Boolean)
      .join(' | ')
  }

  /** Films until `stop` is called, which saves the clip. `since` is the time of its first picture. */
  async film() {
    // The emulator is too slow to film every pixel, and the clips are not larger than this.
    const size = ['--size', '720x1600', '--bit-rate', '4000000']
    this.isFilming = true
    const recorder = spawn('adb', ['-s', SERIAL, 'shell', 'screenrecord', ...size, FILM])
    const ended = new Promise((resolve) => recorder.on('close', resolve))
    await pause(500)
    const since = Date.now()
    await pause(1_000)
    const stop = async (file) => {
      if (file) {
        // The recorder is behind and drops what it has not written. A film also ends with the last change on the
        // screen, so this change shows that it has everything before.
        await this.press('Home')
        await pause(8_000)
      }
      shell('pkill -INT screenrecord')
      await ended
      if (file) adb('pull', FILM, file)
    }
    return { since, stop }
  }

  close = () => within(10_000, 'closing the driver', this.device.close()).catch((error) => console.log(error.message))
}
