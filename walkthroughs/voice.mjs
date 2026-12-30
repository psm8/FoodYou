// Adds the voice and the captions to filmed clips. Windows, because the voice is Microsoft Zira. Needs ffmpeg.
// Usage: node walkthroughs/voice.mjs <directory with the clips>     The results are in its directory "voiced".
import { execFileSync } from 'node:child_process'
import { copyFileSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'

const PAUSE = 0.4 // seconds after a sentence
const MAX_SPEED = 2
const LINE = 46 // characters of a caption that fit in its width

const clips = resolve(process.argv[2])
const voiced = join(clips, 'voiced')
const work = join(clips, 'work')
mkdirSync(voiced, { recursive: true })

const run = (command, ...args) => execFileSync(command, args, { cwd: work, stdio: ['ignore', 'pipe', 'inherit'] }).toString()
const ffmpeg = (...args) => run('ffmpeg', '-v', 'error', '-y', ...args)
const secondsOf = (file) => Number(run('ffprobe', '-v', 'error', '-show_entries', 'format=duration', '-of', 'csv=p=0', file))

for (const name of readdirSync(clips).filter((file) => file.endsWith('.json')).map((file) => file.slice(0, -5))) {
  rmSync(work, { recursive: true, force: true })
  mkdirSync(work)
  copyFileSync('C:/Windows/Fonts/segoeui.ttf', join(work, 'font.ttf'))
  const { title, cues, end } = JSON.parse(readFileSync(join(clips, `${name}.json`)))
  const film = join(clips, `${name}.mp4`)
  if (secondsOf(film) < end) throw new Error(`${name}: the film ends before the scene`)
  speak(cues)
  // The recording has a frame only when the screen changed. A steady one can be cut anywhere.
  ffmpeg('-i', film, '-vf', 'fps=30', '-t', end, 'steady.mp4')
  cues.forEach((cue, index) => captioned(index, cue, cues[index + 1]?.at ?? end))
  writeFileSync(join(work, 'parts.txt'), cues.map((_, index) => `file ${index}.mp4`).join('\n'))
  const file = join(voiced, `${name}.mp4`)
  ffmpeg('-f', 'concat', '-i', 'parts.txt', '-c', 'copy', '-metadata', `title=${title}`, '-movflags', '+faststart', file)
  console.log(`${name}: ${Math.round(secondsOf(file))} s`)
}
rmSync(work, { recursive: true, force: true })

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
    'scale=720:-2',
    `tpad=stop_mode=clone:stop_duration=${length - filmed + 1}`,
    'pad=iw:ih+200:0:0:color=0x202020',
    `drawtext=fontfile=font.ttf:textfile=${index}.txt:expansion=none:fontcolor=white:fontsize=30:line_spacing=8:x=(w-text_w)/2:y=h-100-text_h/2`,
  ].join(',')
  ffmpeg(
    ...['-ss', at, '-t', next - at, '-i', 'steady.mp4', '-i', `${index}.wav`],
    ...['-filter_complex', `[0:v]${picture}[v];[1:a]aresample=44100,apad[a]`, '-map', '[v]', '-map', '[a]', '-t', length],
    ...['-c:v', 'libx264', '-preset', 'veryfast', '-crf', '26', '-pix_fmt', 'yuv420p', '-c:a', 'aac', `${index}.mp4`],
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
