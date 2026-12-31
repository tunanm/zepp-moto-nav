import assert from 'node:assert/strict'
import { test } from 'node:test'
import { format, Tracker } from '../shared/tracker.js'

const go = (d, extra = {}) => ({ st: 'go', i: 1, t: 'l', d, v: 10, r: 'Phố Huế', ...extra })

// Chạy từ `from` tới `to`, 4 lần mỗi giây như trên đồng hồ. Trả về [ms, loại rung].
function run(tracker, from, to) {
  const buzzes = []
  for (let t = from; t <= to; t += 250) {
    const b = tracker.tick(t)
    if (b) buzzes.push([t, b])
  }
  return buzzes
}

test('rung 1 lần ở 200 m và 2 lần ở 50 m, kể cả ở giữa hai gói', () => {
  const t = new Tracker()
  t.receive(go(215), 0)
  assert.deepEqual(run(t, 0, 2900), [[1500, 1]])
  t.receive(go(185), 3000)
  assert.deepEqual(run(t, 3000, 5900), [])
  t.receive(go(60), 6000)
  assert.deepEqual(run(t, 6000, 8900), [[7000, 2]])
  assert.equal(t.report(8900), 'd-31.b1-1-200.b2-1-50')
  assert.equal(t.report(8900), 'd-31')
})

test('khúc rẽ hiện ra khi đã gần thì bỏ mốc 200, khúc mới thì rung lại', () => {
  const t = new Tracker()
  t.receive(go(120, { v: 0 }), 0)
  assert.deepEqual(run(t, 0, 1000), [])
  t.receive(go(30, { i: 2, v: 0 }), 3000)
  assert.deepEqual(run(t, 3000, 4000), [[3000, 2]])
})

test('đi thẳng thì không rung', () => {
  const t = new Tracker()
  t.receive(go(40, { q: 1 }), 0)
  assert.deepEqual(run(t, 0, 5000), [])
})

test('đứng yên thì số mét không giảm và không rung', () => {
  const t = new Tracker()
  t.receive(go(205, { v: 0 }), 0)
  assert.deepEqual(run(t, 0, 9000), [])
  assert.equal(t.view(9000).distance, '210 m')
})

test('mất tín hiệu: báo một lần, vẫn rung theo ước lượng, rồi ẩn số mét', () => {
  const t = new Tracker()
  t.receive(go(330), 0)
  assert.equal(t.view(9000).lost, false)
  assert.deepEqual(run(t, 0, 39000), [[10000, 'lost'], [13000, 1], [28000, 2]])
  assert.equal(t.view(12000).distance, '~210 m')
  assert.equal(t.view(41000).distance, '')
  assert.equal(t.view(41000).turn, 'l')
  t.receive(go(500, { i: 2 }), 42000)
  assert.equal(t.view(42000).lost, false)
  assert.deepEqual(run(t, 42000, 51000), [])
})

test('đã đến nơi thì không báo mất tín hiệu', () => {
  const t = new Tracker()
  t.receive({ st: 'end' }, 0)
  assert.deepEqual(run(t, 0, 20000), [])
  assert.equal(t.view(20000).turn, 'd')
})

test('tính lại đường không làm rung lại khúc cũ', () => {
  const t = new Tracker()
  t.receive(go(190, { v: 0 }), 0)
  t.receive(go(40, { v: 0 }), 3000)
  assert.deepEqual(run(t, 3000, 3000), [[3000, 2]])
  t.receive({ st: 're' }, 6000)
  t.receive(go(45, { v: 0 }), 9000)
  assert.deepEqual(run(t, 9000, 10000), [])
})

test('không có số mét thì vẫn hiện hướng và không rung', () => {
  const t = new Tracker()
  t.receive({ st: 'go', i: 1, t: 'l', r: 'A' }, 0)
  assert.deepEqual(run(t, 0, 5000), [])
  assert.deepEqual([t.view(0).turn, t.view(0).distance, t.view(0).road], ['l', '', 'A'])
  t.receive(go(180, { i: 1, v: 0 }), 5000)
  assert.deepEqual(run(t, 5000, 5000), [[5000, 1]])
})

test('định dạng số mét', () => {
  assert.deepEqual([4, 48, 104, 999, 1240].map(format), ['5 m', '50 m', '100 m', '1000 m', '1,2 km'])
})
