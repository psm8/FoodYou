// A stand-in for the photo server: it speaks the same https and JSON, and answers what a scene tells it to.
import { randomUUID } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { createServer } from 'node:https'

const PORT = 8443

/** The host of the emulator, as the emulator sees it. */
export const PHOTO_SERVER = { address: `https://10.0.2.2:${PORT}`, key: 'walkthrough' }

export async function startPhotoServer(certificateDir) {
  // What the next photos show: the name of a food on the phone, its weight and whether it is in a pack.
  let shown
  let confirmations = []

  const server = createServer(
    { key: readFileSync(`${certificateDir}/key.pem`), cert: readFileSync(`${certificateDir}/cert.pem`) },
    async (request, response) => {
      const body = Buffer.concat(await request.toArray())
      const reply = (status, json) => {
        console.log(`photo server: ${request.method} ${request.url} -> ${status}`)
        response.writeHead(status, { 'Content-Type': 'application/json' })
        response.end(json && JSON.stringify(json))
      }
      if (request.headers.authorization !== `Bearer ${PHOTO_SERVER.key}`) return reply(401)
      if (request.url === '/key') return reply(204)
      if (request.method === 'POST' && request.url === '/recognitions') {
        const { photo, foods } = await readForm(request, body)
        if (!isJpeg(photo)) return reply(400)
        const listed = foods.find(({ name }) => name.includes(shown.food))
        return reply(200, {
          photoId: randomUUID(),
          food: listed ? { type: 'listed', id: listed.id, unsure: false } : { type: 'packaged_product' },
          scale: { type: 'weight', grams: shown.grams },
          packaging: shown.packaging ?? false,
        })
      }
      if (request.method === 'PUT') {
        confirmations.push(JSON.parse(body))
        return reply(204)
      }
      reply(404)
    },
  )
  await new Promise((resolve) => server.listen(PORT, resolve))
  return {
    show: (food) => {
      shown = food
      confirmations = []
    },
    /** Checks what the app told the server about the photo. */
    confirmed: ({ grams, meaning }) => {
      if (confirmations.length !== 1 || confirmations[0].grams !== grams || confirmations[0].meaning !== meaning)
        throw new Error(`the server was told ${JSON.stringify(confirmations)}`)
    },
    close: () => server.close(),
  }
}

async function readForm(request, body) {
  const form = await new Response(body, { headers: { 'Content-Type': request.headers['content-type'] } }).formData()
  return {
    photo: Buffer.from(await form.get('photo').arrayBuffer()),
    foods: JSON.parse(await text(form.get('foods'))),
  }
}

const isJpeg = (photo) => photo[0] === 0xff && photo[1] === 0xd8

const text = (part) => (typeof part === 'string' ? part : part.text())
