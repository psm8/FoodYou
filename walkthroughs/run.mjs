// Performs the scenes on the emulator in DEVICE and checks each result.
// Usage: node walkthroughs/run.mjs [--film] [--shard 1/4] [scene or clip ...]     (none: all of them, films are in out/clips)
import { mkdirSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { parseArgs } from 'node:util'
import { clips as topics } from './clips.mjs'
import { openApp, pause } from './phone.mjs'
import { startPhotoServer } from './photo-server.mjs'

const { values, positionals } = parseArgs({
  allowPositionals: true,
  options: { film: { type: 'boolean' }, shard: { type: 'string', default: '1/1' } },
})

const here = import.meta.dirname
const out = join(here, 'out')
const clips = join(out, 'clips')
mkdirSync(out, { recursive: true })
rmSync(clips, { recursive: true, force: true })
if (values.film) mkdirSync(clips)
// Also when the script itself breaks: no video of a run that failed.
process.on('exit', (code) => code && rmSync(clips, { recursive: true, force: true }))

const scenes = await chooseScenes()
const server = await startPhotoServer(out)
const failed = []
for (const [name, scene] of scenes) {
  if (await perform(name, scene)) continue
  failed.push(name)
  if (values.film) break
}
server.close()

console.log(`\n${scenes.length - failed.length} of ${scenes.length} scenes passed`)
if (failed.length) console.log(`failed: ${failed.join(', ')}`)
process.exit(failed.length ? 1 : 0)

async function chooseScenes() {
  const all = {}
  for (const file of readdirSync(join(here, 'scenes')).sort()) Object.assign(all, await import(`./scenes/${file}`))
  const filmed = Object.values(topics).flatMap(({ scenes }) => scenes)
  const misplaced = [...Object.keys(all), ...filmed].filter((name) => !all[name] || filmed.filter((it) => it === name).length !== 1)
  if (misplaced.length) throw new Error(`not in exactly one clip of clips.mjs: ${misplaced.join(', ')}`)
  const wanted = positionals.flatMap((name) => topics[name]?.scenes ?? name)
  const unknown = wanted.filter((name) => !all[name])
  if (unknown.length) throw new Error(`no scene or clip named ${unknown.join(', ')}`)
  const [shard, shards] = values.shard.split('/').map(Number)
  return Object.entries(all)
    .filter(([name]) => !wanted.length || wanted.includes(name))
    .filter((_, index) => index % shards === shard - 1)
}

/** A scene is performed once: when it fails, it stays failed. */
async function perform(name, scene) {
  const startedAt = Date.now()
  let sentence = 'before the first sentence'
  const cues = []
  let phone, film
  try {
    phone = await openApp(scene.at, scene.language)
    await scene.prepare?.(phone, server)
    if (values.film) film = await phone.film()
    const seconds = () => (Date.now() - film.since) / 1000
    await scene.perform({
      phone,
      server,
      say: async (text) => {
        sentence = text
        if (!values.film) return
        await cues.at(-1)?.held
        // About the speed of the voice. The voice itself is added later, on a machine that has it.
        cues.push({ at: seconds(), text, held: pause(1_000 + text.split(' ').length * 330) })
        await pause(1_200)
      },
    })
    if (values.film) {
      await cues.at(-1).held
      // Time to see what the last step did.
      await pause(3_000)
      const story = { title: scene.title, cues: cues.map(({ at, text }) => ({ at, text })), end: seconds() }
      await film.stop(join(clips, `${name}.mp4`))
      writeFileSync(join(clips, `${name}.json`), JSON.stringify(story, null, 2))
    }
    console.log(`PASS ${name} (${Math.round((Date.now() - startedAt) / 1000)} s)`)
    return true
  } catch (error) {
    console.log(`FAIL ${name}: "${sentence}"\n     ${error.message.split('\n')[0]}`)
    if (phone) await describeFailure(name, phone, film)
    return false
  } finally {
    await phone?.close()
  }
}

/** What does not work here must not hide the other scenes. */
async function describeFailure(name, phone, film) {
  try {
    writeFileSync(join(out, `${name}.png`), phone.screenshot())
    writeFileSync(join(out, `${name}.log`), phone.log())
    console.log(`     on the screen: ${phone.describeScreen()}`)
    await film?.stop()
  } catch (error) {
    console.log(`     the failure could not be described: ${error.message}`)
  }
}
