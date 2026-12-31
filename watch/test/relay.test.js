import assert from 'node:assert/strict'
import { test } from 'node:test'
import { Counter } from '../shared/counter.js'
import { Relay } from '../shared/relay.js'

const tick = (ms = 5) => new Promise((resolve) => setTimeout(resolve, ms))

// Điện thoại giả: trả lần lượt các phản hồi cho /v1/next, hết thì treo.
function setup(responses, { send } = {}) {
  const requests = []
  const sent = []
  const relay = new Relay({
    fetch: async (request) => {
      requests.push(request)
      if (request.method === 'POST') return { status: 200, body: '{"ok":true}' }
      if (responses.length === 0) return new Promise(() => {})
      const next = responses.shift()
      if (next instanceof Error) throw next
      return next
    },
    send: send ?? (async (msg) => void sent.push(msg)),
    log: () => {},
    key: 'k1',
  })
  return { relay, requests, sent }
}

const packet = (seq, run = 7) => ({ status: 200, body: JSON.stringify({ v: 1, run, seq, total: 9 }) })

test('không hỏi điện thoại trước khi đồng hồ lên tiếng', async () => {
  const { relay, requests } = setup([packet(1)])
  await tick()
  assert.equal(requests.length, 0)
  relay.onWatchMessage({ method: 'hello' })
  await tick()
  assert.match(requests[0].url, /\/v1\/next\?run=0&after=0&/)
  relay.stop()
})

test('chuyển gói và hỏi tiếp từ gói cuối, chỉ một vòng lặp', async () => {
  const { relay, requests, sent } = setup([packet(1), { status: 200, body: { run: 7, seq: 2, total: 9 } }])
  relay.onWatchMessage({ method: 'hello' })
  relay.onWatchMessage({ method: 'hello' })
  await tick()
  assert.deepEqual(sent.map((m) => m.params.seq), [1, 2])
  assert.equal(requests.length, 3)
  assert.match(requests[2].url, /run=7&after=2/)
  relay.stop()
})

test('xác nhận được gửi về điện thoại kèm thời gian BLE', async () => {
  const { relay, requests } = setup([packet(1)])
  relay.onWatchMessage({ method: 'hello' })
  await tick()
  relay.onWatchMessage({ method: 'ack', params: { run: 7, seq: 1, rx: 1, boot: 'ab', battery: 80 } })
  await tick()
  const ack = requests.find((r) => r.method === 'POST')
  assert.match(ack.body, /^key=k1&run=7&seq=1&rx=1&boot=ab&battery=80&ble=\d+$/)
  relay.stop()
})

test('lỗi HTTP được báo sang đồng hồ rồi thử lại', async () => {
  const { relay, sent } = setup([new Error('refused'), { status: 500, body: '' }, packet(1)])
  relay.onWatchMessage({ method: 'hello' })
  await tick(6100)
  assert.deepEqual(sent.map((m) => m.method), ['link', 'link', 'pkt'])
  assert.deepEqual(sent.slice(0, 2).map((m) => m.params.error), ['refused', 'http 500'])
  relay.stop()
})

test('lỗi được kể lại trong yêu cầu kế tiếp, xong thì thôi', async () => {
  const { relay, requests } = setup([packet(1), new Error('timeout!'), packet(2)])
  relay.onWatchMessage({ method: 'hello' })
  await tick(3100)
  const diag = requests.map((r) => (r.url.match(/&diag=(.*)$/) || [])[1])
  assert.match(diag[0], /^id-\w+\.start-1\./)
  assert.equal(diag[1], undefined)
  assert.match(diag[2], /start-0\.late-0\.http-1\.timeout_\.send-0\.idle-0$/)
  assert.equal(diag[3], undefined)
  relay.stop()
})

test('gói dẫn đường và số mét đang hiện đi qua nguyên vẹn', async () => {
  const nav = { st: 'go', i: 1, t: 'l', d: 120, r: 'Phố Huế' }
  const { relay, requests, sent } = setup([{ status: 200, body: { v: 1, run: 7, seq: 1, total: 0, nav } }])
  relay.onWatchMessage({ method: 'hello' })
  await tick()
  assert.match(requests[0].url, /&key=k1/)
  assert.deepEqual(sent[0].params.nav, nav)
  relay.onWatchMessage({ method: 'ack', params: { run: 7, seq: 1, rx: 1, boot: 'ab', shown: 'd-110.b1-1-198' } })
  await tick()
  assert.match(requests.find((r) => r.method === 'POST').body, /&shown=d-110\.b1-1-198&/)
  relay.stop()
})

test('BLE nghẽn không giữ vòng lấy gói', async () => {
  const { relay, requests } = setup([packet(1), packet(2)], { send: () => new Promise(() => {}) })
  relay.onWatchMessage({ method: 'hello' })
  await tick()
  assert.equal(requests.length, 3)
  relay.stop()
})

test('bộ đếm bỏ gói trùng, đếm gói mất, và làm lại khi có lượt đo mới', () => {
  const c = new Counter()
  assert.equal(c.receive({ run: 1, seq: 1, total: 9 }), true)
  assert.equal(c.receive({ run: 1, seq: 1, total: 9 }), false)
  assert.equal(c.receive({ run: 1, seq: 4, total: 9 }), true)
  assert.deepEqual([c.rx, c.missed], [2, 2])
  assert.equal(c.receive({ run: 2, seq: 1, total: 9 }), true)
  assert.deepEqual([c.rx, c.missed], [1, 0])
})
