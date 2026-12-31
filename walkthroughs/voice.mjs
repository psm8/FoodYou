// Makes the clips of clips.mjs from the filmed scenes: phone on the left, captions beside it, and the voice.
// Windows, because the voice is Microsoft Zira. Needs ffmpeg.
// Usage: node walkthroughs/voice.mjs <directory with the filmed scenes>     The clips are in its directory "voiced".
import { execFileSync } from 'node:child_process'
import { copyFileSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { clips } from './clips.mjs'

const PAUSE = 0.4 // seconds after a sentence
const MAX_SPEED = 2
const LINE = 34 // characters of a caption that fit beside the phone
const LOUDNESS = 'loudnorm=I=-16:TP=-1.5'

const filmed = resolve(process.argv[2])
const voiced = join(filmed, 'voiced')
const work = join(filmed, 'work')
rmSync(voiced, { recursive: true, force: true })
mkdirSync(voiced, { recursive: true })

const run = (command, ...args) => execFileSync(command, args, { cwd: work, stdio: ['ignore', 'pipe', 'inherit'] }).toString()
const ffmpeg = (...args) => run('ffmpeg', '-v', 'error', '-y', ...args)
const secondsOf = (file) => Number(run('ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', file))

const there = readdirSync(filmed).filter((file) => file.endsWith('.json')).map((file) => file.slice(0, -5))
if (!there.length) throw new Error(`no filmed scene in ${filmed}`)
for (const [name, { title, scenes }] of Object.entries(clips)) {
  if (!scenes.some((scene) => there.includes(scene))) continue
  const missing = scenes.filter((scene) => !there.includes(scene))
  if (missing.length) throw new Error(`${name}: not filmed: ${missing.join(', ')}`)
  const parts = scenes.map(voicedScene)
  writeFileSync(join(voiced, 'parts.txt'), parts.map(({ file }) => `file ${file}`).join('\n'))
  const file = join(voiced, `${name}.mp4`)
  ffmpeg('-f', 'concat', '-i', join(voiced, 'parts.txt'), '-c:v', 'copy', '-af', LOUDNESS, '-ar', '48000', '-c:a', 'aac', '-movflags', '+faststart', file)
  for (const part of parts) rmSync(join(voiced, part.file))
  rmSync(join(voiced, 'parts.txt'))
  writeFileSync(join(voiced, `${name}.json`), JSON.stringify({ title, description: parts.map((part) => part.title).join('\n') }, null, 2))
  console.log(`${name}: ${Math.round(secondsOf(file))} s`)
}
rmSync(work, { recursive: true, force: true })

/** One scene with voice and captions. */
function voicedScene(name) {
  rmSync(work, { recursive: true, force: true })
  mkdirSync(work)
  copyFileSync('C:/Windows/Fonts/segoeui.ttf', join(work, 'font.ttf'))
  const { title, cues, end } = JSON.parse(readFileSync(join(filmed, `${name}.json`)))
  const film = join(filmed, `${name}.mp4`)
  if (secondsOf(film) < end) throw new Error(`${name}: the film ends before the scene`)
  writeFileSync(join(work, 'title.txt'), title)
  speak(cues)
  // The recording has a frame only when the screen changed. A steady one can be cut anywhere.
  ffmpeg('-i', film, '-vf', 'fps=30', '-t', end, 'steady.mp4')
  cues.forEach((cue, index) => captioned(index, cue, cues[index + 1]?.at ?? end))
  writeFileSync(join(work, 'parts.txt'), cues.map((_, index) => `file ${index}.mkv`).join('\n'))
  const file = `scene-${name}.mkv`
  ffmpeg('-f', 'concat', '-i', 'parts.txt', '-c', 'copy', join(voiced, file))
  return { file, title }
}

/** Speaks each sentence into 0.wav, 1.wav and so on. */
function speak(cues) {
  writeFileSync(join(work, 'sentences.json'), JSON.stringify(cues.map(({ text }) => text)))
  writeFileSync(
    join(work, 'speak.ps1'),
    `Add-Type -AssemblyName System.Speech
$voice = New-Object System.Speech.Synthesis.SpeechSynthesizer
$voice.SelectVoice('Microsoft Zira Desktop')
$index = 0
foreach ($text in (Get-Content sentences.json -Raw -Encoding UTF8 | ConvertFrom-Json)) {
  $voice.SetOutputToWaveFile((Join-Path $PWD "$index.wav"))
  $voice.Speak($text)
  $index++
}
$voice.Dispose()`,
  )
  run('powershell', '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', 'speak.ps1')
}

/**
 * The part of the film from this sentence to the next. Its last picture stays until the sentence is spoken. What is
 * longer than the sentence is mostly waiting for the emulator, so it is played faster.
 */
function captioned(index, { at, text }, next) {
  writeFileSync(join(work, `${index}.txt`), wrap(text))
  const spoken = secondsOf(`${index}.wav`) + PAUSE
  const speed = Math.min(MAX_SPEED, Math.max(1, (next - at) / spoken))
  const filmed = (next - at) / speed
  const length = Math.max(filmed, spoken)
  const picture = [
    `setpts=PTS/${speed}`,
    'scale=-2:1080',
    `tpad=stop_mode=clone:stop_duration=${length - filmed + 1}`,
    'pad=1920:1080:180:0:color=0x202020',
    'drawtext=fontfile=font.ttf:textfile=title.txt:expansion=none:fontcolor=0xa8c7d6:fontsize=40:x=800:y=150',
    `drawtext=fontfile=font.ttf:textfile=${index}.txt:expansion=none:fontcolor=white:fontsize=56:line_spacing=18:x=800:y=(h-text_h)/2`,
  ].join(',')
  ffmpeg(
    ...['-ss', at, '-t', next - at, '-i', 'steady.mp4', '-i', `${index}.wav`],
    ...['-filter_complex', `[0:v]${picture}[v];[1:a]aresample=44100,apad[a]`, '-map', '[v]', '-map', '[a]', '-t', length],
    ...['-c:v', 'libx264', '-preset', 'veryfast', '-crf', '26', '-pix_fmt', 'yuv420p', '-c:a', 'pcm_s16le', `${index}.mkv`],
  )
}

function wrap(text) {
  const lines = ['']
  for (const word of text.split(' ')) {
    if (`${lines.at(-1)} ${word}`.length > LINE) lines.push(word)
    else lines[lines.length - 1] = `${lines.at(-1)} ${word}`.trim()
  }
  return lines.join('\n')
}
